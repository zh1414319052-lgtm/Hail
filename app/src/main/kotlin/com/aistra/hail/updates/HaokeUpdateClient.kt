/*
 * Copyright (C) 2026 Haoke Community Contributors
 *
 * This file is part of Hail (Haoke Community Edition).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.aistra.hail.updates

import org.json.JSONObject
import org.json.JSONTokener
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

internal interface UpdateStore {
    fun read(key: String): String?
    fun write(key: String, value: String)
}

internal class UpdateCancellation {
    private val cancelled = AtomicBoolean(false)
    private val onCancelRef = AtomicReference<(() -> Unit)?>(null)

    val isCancelled: Boolean
        get() = cancelled.get()

    fun setOnCancel(action: (() -> Unit)?) {
        onCancelRef.set(action)
        if (cancelled.get() && action != null) {
            if (onCancelRef.compareAndSet(action, null)) {
                runCatching { action.invoke() }
            }
        }
    }

    fun cancel() {
        if (cancelled.compareAndSet(false, true)) {
            onCancelRef.getAndSet(null)?.let { runCatching { it.invoke() } }
        }
    }
}

internal enum class UpdateCheckStatus {
    AVAILABLE,
    CURRENT,
    SKIPPED,
    CANCELLED,
    INVALID,
    UNAVAILABLE,
    INCOMPATIBLE,
    UNSUPPORTED
}

internal data class UpdateCheckResult(
    val status: UpdateCheckStatus,
    val release: UpdateRelease? = null,
    val expiresAtMillis: Long? = null,
    val retryAfterMillis: Long? = null
)

internal class HaokeUpdateClient(
    private val identity: UpdateIdentity,
    private val verifier: UpdateManifestVerifier,
    private val store: UpdateStore,
    private val fetcher: (UpdateCancellation) -> ByteArray,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val stateLock = Any()
    private val flightLock = Any()

    private class ActiveFlight(
        val token: UpdateCancellation,
        @Volatile var automatic: Boolean
    ) {
        val latch = CountDownLatch(1)
        @Volatile var result: UpdateCheckResult = UpdateCheckResult(UpdateCheckStatus.CANCELLED)
    }

    private var currentFlight: ActiveFlight? = null

    fun check(manual: Boolean = false): UpdateCheckResult {
        var joinedFlight: ActiveFlight? = null
        var ownedFlight: ActiveFlight? = null

        synchronized(flightLock) {
            val existing = currentFlight
            if (existing != null) {
                if (manual) {
                    existing.automatic = false
                }
                joinedFlight = existing
            } else {
                val fresh = ActiveFlight(UpdateCancellation(), automatic = !manual)
                currentFlight = fresh
                ownedFlight = fresh
            }
        }

        val joined = joinedFlight
        if (joined != null) {
            joined.latch.await()
            val result = joined.result
            if (manual && (result.status == UpdateCheckStatus.SKIPPED || result.status == UpdateCheckStatus.CANCELLED)) {
                return check(manual = true)
            }
            return result
        }

        val flight = ownedFlight!!
        val outcome = try {
            executeCheck(flight)
        } finally {
            synchronized(flightLock) {
                if (currentFlight === flight) {
                    currentFlight = null
                }
            }
        }
        flight.result = outcome
        flight.latch.countDown()
        return outcome
    }

    fun cancelAutomatic() {
        val tokenToCancel = synchronized(flightLock) {
            val flight = currentFlight
            if (flight != null && flight.automatic) flight.token else null
        }
        tokenToCancel?.cancel()
    }

    private fun executeCheck(flight: ActiveFlight): UpdateCheckResult {
        val token = flight.token
        try {
            val now = clock()
            val preCheck = synchronized(stateLock) {
                val state = readStateLocked()
                val lastCheckAt = state.lastCheckAt
                val elapsed = if (lastCheckAt != null) now - lastCheckAt else null
                if (flight.automatic && elapsed != null && elapsed in 0L until AUTOMATIC_DEBOUNCE_MILLIS) {
                    return UpdateCheckResult(
                        status = UpdateCheckStatus.SKIPPED,
                        retryAfterMillis = AUTOMATIC_DEBOUNCE_MILLIS - elapsed
                    )
                }
                val updated = state.copy(lastCheckAt = now)
                writeStateLocked(updated)
                updated
            }

            if (token.isCancelled) {
                return UpdateCheckResult(UpdateCheckStatus.CANCELLED)
            }

            val bytes = fetcher(token)
            if (token.isCancelled) {
                return UpdateCheckResult(UpdateCheckStatus.CANCELLED)
            }

            val verifyNow = clock()
            val manifest = verifier.verify(bytes, identity, verifyNow)
            if (token.isCancelled) {
                return UpdateCheckResult(UpdateCheckStatus.CANCELLED)
            }

            val latestState = synchronized(stateLock) {
                val current = readStateLocked()
                val prevRev = current.revision ?: -1L
                if (manifest.revision < prevRev) {
                    throw UpdateValidationException()
                }
                if (manifest.revision == prevRev && current.digest != manifest.contentDigest) {
                    throw UpdateValidationException()
                }
                val prevMaxVer = current.maxVersionCode ?: 0L
                val manifestRelease = manifest.release
                if (manifest.status == UpdateManifestVerifier.STATUS_PUBLISHED &&
                    manifestRelease != null &&
                    manifestRelease.versionCode < prevMaxVer
                ) {
                    throw UpdateValidationException()
                }
                val nextMaxVer = if (manifestRelease != null) {
                    maxOf(prevMaxVer, manifestRelease.versionCode)
                } else {
                    current.maxVersionCode
                }
                val updated = current.copy(
                    revision = manifest.revision,
                    digest = manifest.contentDigest,
                    maxVersionCode = nextMaxVer
                )
                writeStateLocked(updated)
                updated
            }

            if (token.isCancelled) {
                return UpdateCheckResult(UpdateCheckStatus.CANCELLED)
            }

            val release = manifest.release
            if (release == null || release.versionCode <= identity.versionCode) {
                return UpdateCheckResult(UpdateCheckStatus.CURRENT)
            }
            if (!release.isCompatible(identity)) {
                return UpdateCheckResult(UpdateCheckStatus.INCOMPATIBLE)
            }
            if (flight.automatic && isSuppressed(latestState, release, clock())) {
                return UpdateCheckResult(UpdateCheckStatus.SKIPPED)
            }
            if (preCheck.lastCheckAt == null) {
                return UpdateCheckResult(UpdateCheckStatus.UNAVAILABLE)
            }
            return UpdateCheckResult(
                status = UpdateCheckStatus.AVAILABLE,
                release = release,
                expiresAtMillis = manifest.expiresAtMillis
            )
        } catch (_: UpdateValidationException) {
            return UpdateCheckResult(UpdateCheckStatus.INVALID)
        } catch (_: Throwable) {
            return UpdateCheckResult(
                if (token.isCancelled) UpdateCheckStatus.CANCELLED else UpdateCheckStatus.UNAVAILABLE
            )
        }
    }

    /**
     * Persists prompt acknowledgement synchronously at the actual UI presentation boundary.
     * Rolls back persistence if the route becomes unsafe or the UI fails to open.
     */
    fun present(
        result: UpdateCheckResult,
        automatic: Boolean,
        canPresent: () -> Boolean,
        show: () -> Unit
    ): Boolean {
        val release = result.release ?: return false
        val expiresAt = result.expiresAtMillis ?: return false
        return synchronized(stateLock) {
            fun isReady(): Boolean = canPresent() && expiresAt > clock()
            if (!isReady()) return false

            val previous = try {
                readStateLocked()
            } catch (_: Throwable) {
                return false
            }

            if (automatic && isSuppressed(previous, release, clock())) {
                return false
            }

            val acknowledged = previous.copy(
                promptedVersion = release.versionCode,
                snoozedVersion = null,
                snoozeUntil = null
            )
            try {
                writeStateLocked(acknowledged)
            } catch (_: Throwable) {
                return false
            }

            if (!isReady()) {
                runCatching { writeStateLocked(previous) }
                return false
            }

            try {
                show()
            } catch (e: Throwable) {
                runCatching { writeStateLocked(previous) }
                throw e
            }
            true
        }
    }

    fun ignore(release: UpdateRelease): Boolean = synchronized(stateLock) {
        try {
            val state = readStateLocked()
            writeStateLocked(
                state.copy(
                    ignoredVersion = release.versionCode,
                    snoozedVersion = null,
                    snoozeUntil = null
                )
            )
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun snooze(release: UpdateRelease): Boolean = synchronized(stateLock) {
        try {
            val state = readStateLocked()
            writeStateLocked(
                state.copy(
                    snoozedVersion = release.versionCode,
                    snoozeUntil = clock() + SNOOZE_DURATION_MILLIS
                )
            )
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun isSuppressed(state: PersistedState, release: UpdateRelease, nowMillis: Long): Boolean {
        val version = release.versionCode
        if (state.ignoredVersion == version) return true

        val snoozedVersion = state.snoozedVersion
        val snoozeUntil = state.snoozeUntil ?: 0L
        if (snoozedVersion == null || snoozedVersion == version) {
            if (snoozeUntil > nowMillis) return true
            if (snoozedVersion == version && snoozeUntil > 0L) return false
        }
        return state.promptedVersion == version
    }

    private data class PersistedState(
        val revision: Long? = null,
        val digest: String? = null,
        val maxVersionCode: Long? = null,
        val lastCheckAt: Long? = null,
        val promptedVersion: Long? = null,
        val ignoredVersion: Long? = null,
        val snoozedVersion: Long? = null,
        val snoozeUntil: Long? = null
    )

    private fun readStateLocked(): PersistedState {
        val raw = store.read(identity.storageKey) ?: return PersistedState()
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) {
            throw IllegalStateException("Corrupt update state")
        }
        val tokener = JSONTokener(trimmed)
        val parsed = tokener.nextValue()
        if (parsed !is JSONObject || tokener.nextClean() != '\u0000') {
            throw IllegalStateException("Corrupt update state")
        }

        val revision = optionalNonNegativeLong(parsed, "revision")
        val digest = if (parsed.has("digest") && !parsed.isNull("digest")) {
            val d = parsed.opt("digest") as? String
                ?: throw IllegalStateException("Invalid digest")
            if (!DIGEST_PATTERN.matches(d)) throw IllegalStateException("Invalid digest format")
            d
        } else {
            null
        }
        if (revision != null && digest == null) {
            throw IllegalStateException("Missing digest for revision")
        }

        // Validate legacy lastAttempt if present before retiring it on next write.
        optionalNonNegativeLong(parsed, "lastAttempt")

        return PersistedState(
            revision = revision,
            digest = digest,
            maxVersionCode = optionalNonNegativeLong(parsed, "maxVersionCode"),
            lastCheckAt = optionalNonNegativeLong(parsed, "lastCheckAt"),
            promptedVersion = optionalNonNegativeLong(parsed, "promptedVersion"),
            ignoredVersion = optionalNonNegativeLong(parsed, "ignoredVersion"),
            snoozedVersion = optionalNonNegativeLong(parsed, "snoozedVersion"),
            snoozeUntil = optionalNonNegativeLong(parsed, "snoozeUntil")
        )
    }

    private fun optionalNonNegativeLong(obj: JSONObject, key: String): Long? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val raw = obj.opt(key)
        val value = when (raw) {
            is Int -> raw.toLong()
            is Long -> raw
            else -> throw IllegalStateException("Invalid integer field $key")
        }
        if (value < 0L) throw IllegalStateException("Negative field $key")
        return value
    }

    private fun writeStateLocked(state: PersistedState) {
        val json = JSONObject()
        state.revision?.let { json.put("revision", it) }
        state.digest?.let { json.put("digest", it) }
        state.maxVersionCode?.let { json.put("maxVersionCode", it) }
        state.lastCheckAt?.let { json.put("lastCheckAt", it) }
        state.promptedVersion?.let { json.put("promptedVersion", it) }
        state.ignoredVersion?.let { json.put("ignoredVersion", it) }
        state.snoozedVersion?.let { json.put("snoozedVersion", it) }
        state.snoozeUntil?.let { json.put("snoozeUntil", it) }
        store.write(identity.storageKey, json.toString())
    }

    companion object {
        const val AUTOMATIC_DEBOUNCE_MILLIS = 60_000L
        const val SNOOZE_DURATION_MILLIS = 24L * 60L * 60L * 1000L
        private val DIGEST_PATTERN = Regex("""^[0-9a-f]{64}$""")
    }
}
