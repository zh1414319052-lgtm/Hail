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

import net.i2p.crypto.eddsa.EdDSAEngine
import net.i2p.crypto.eddsa.EdDSAPublicKey
import net.i2p.crypto.eddsa.spec.EdDSANamedCurveTable
import net.i2p.crypto.eddsa.spec.EdDSAPublicKeySpec
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URI
import java.security.MessageDigest
import java.util.Locale

internal class UpdateValidationException : Exception()

internal data class UpdateIdentity(
    val softwareId: String,
    val applicationId: String,
    val channel: String,
    val versionCode: Long,
    val certificateSha256: String,
    val sdkInt: Int,
    val supportedAbis: List<String>
) {
    val storageKey: String
        get() = "haoke_updates_v1.$softwareId.$applicationId.$channel.${certificateSha256.take(16)}"
}

internal data class UpdateRelease(
    val releaseId: String,
    val softwareId: String,
    val versionCode: Long,
    val versionName: String,
    val publishedAtMillis: Long,
    val publishedAtCanonical: String,
    val notesZh: String,
    val notesEn: String,
    val pageUrl: String,
    val apkSha256: String,
    val certificateSha256: String,
    val sizeBytes: Long,
    val minSdk: Int,
    val abis: List<String>
) {
    fun isCompatible(identity: UpdateIdentity): Boolean =
        identity.sdkInt >= minSdk && abis.any { it in identity.supportedAbis }

    fun localizedNotes(locale: Locale): String =
        if (locale.language.equals("zh", ignoreCase = true)) notesZh else notesEn

    internal fun toCanonicalJsonArray(): JSONArray = JSONArray().apply {
        put(releaseId)
        put(softwareId)
        put(versionCode)
        put(versionName)
        put(publishedAtCanonical)
        put(notesZh)
        put(notesEn)
        put(pageUrl)
        put(apkSha256)
        put(certificateSha256)
        put(sizeBytes)
        put(minSdk)
        put(JSONArray(abis.sorted()))
    }
}

internal data class UpdateManifest(
    val revision: Long,
    val status: String,
    val issuedAtMillis: Long,
    val expiresAtMillis: Long,
    val release: UpdateRelease?
) {
    /**
     * Stable digest over business fields while ignoring renewed issuedAt/expiresAt timestamps.
     * Prevents silently swapping payload content at the same revision.
     */
    val contentDigest: String by lazy {
        val canonical = JSONArray().apply {
            put(status)
            if (release == null) {
                put(JSONObject.NULL)
            } else {
                put(release.toCanonicalJsonArray())
            }
        }
        StrictEncoding.sha256Hex(canonical.toString().toByteArray(Charsets.UTF_8))
    }
}

internal class UpdateManifestVerifier(
    trustedKeys: Map<String, ByteArray>,
    private val allowedPairings: Set<Pair<String, String>> = setOf(
        HaokeUpdateConfig.STABLE_PACKAGE to HaokeUpdateConfig.CHANNEL_STABLE,
        HaokeUpdateConfig.QA_PACKAGE to HaokeUpdateConfig.CHANNEL_QA
    )
) {
    private val keys: Map<String, ByteArray> = trustedKeys.mapValues { (_, value) -> value.copyOf() }

    fun verify(envelopeBytes: ByteArray, identity: UpdateIdentity, nowMillis: Long): UpdateManifest {
        try {
            requireValid(envelopeBytes.isNotEmpty() && envelopeBytes.size <= MAX_ENVELOPE_BYTES)
            val envelope = parseStrictJsonObject(StrictEncoding.decodeUtf8Strict(envelopeBytes))

            requireValid(stringOrNull(envelope, "algorithm") == "Ed25519")
            val keyId = requireText(envelope, "keyId", 80)
            val publicKeyBytes = keys[keyId]
            requireValid(publicKeyBytes != null && publicKeyBytes.size == ED25519_PUBLIC_KEY_BYTES)

            val payloadText = requireText(envelope, "payload", MAX_BASE64_PAYLOAD_CHARS)
            val signatureText = requireText(envelope, "signature", ED25519_SIGNATURE_BASE64_CHARS)
            val payloadBytes = StrictEncoding.decodeBase64(payloadText, MAX_PAYLOAD_BYTES)
            val signatureBytes = StrictEncoding.decodeBase64(signatureText, ED25519_SIGNATURE_BYTES)
            requireValid(signatureBytes.size == ED25519_SIGNATURE_BYTES)

            requireValid(verifyEd25519Signature(publicKeyBytes!!, payloadBytes, signatureBytes))

            val payload = parseStrictJsonObject(StrictEncoding.decodeUtf8Strict(payloadBytes))
            requireValid(requireSafeInt(payload, "schemaVersion", min = 1) == 1L)

            val applicationId = requireText(payload, "applicationId", 128)
            val channel = requireText(payload, "channel", 32)
            requireValid(applicationId == identity.applicationId && channel == identity.channel)
            requireValid((identity.applicationId to identity.channel) in allowedPairings)

            val revision = requireSafeInt(payload, "revision", min = 0)
            val issuedAt = StrictEncoding.parseUtcIso8601(requireText(payload, "issuedAt", 32))
            val expiresAt = StrictEncoding.parseUtcIso8601(requireText(payload, "expiresAt", 32))

            requireValid(issuedAt.epochMillis <= nowMillis + MAX_CLOCK_SKEW_MILLIS)
            requireValid(expiresAt.epochMillis > nowMillis)
            requireValid(expiresAt.epochMillis > issuedAt.epochMillis)
            requireValid(expiresAt.epochMillis - issuedAt.epochMillis <= MAX_LIFETIME_MILLIS)

            val status = requireText(payload, "status", 16)
            requireValid(status == STATUS_PUBLISHED || status == STATUS_WITHDRAWN || status == STATUS_NONE)

            val release: UpdateRelease?
            if (status == STATUS_PUBLISHED) {
                requireValid(revision > 0L)
                val relObj = requireJsonObject(payload, "release")
                release = parsePublishedRelease(relObj, identity, issuedAt.epochMillis)
            } else {
                if (status == STATUS_NONE) {
                    requireValid(revision == 0L)
                }
                requireValid(payload.has("release") && payload.isNull("release"))
                release = null
            }

            return UpdateManifest(
                revision = revision,
                status = status,
                issuedAtMillis = issuedAt.epochMillis,
                expiresAtMillis = expiresAt.epochMillis,
                release = release
            )
        } catch (_: Throwable) {
            // Never leak payload bodies, crypto internals, or untrusted URLs in exception messages.
            throw UpdateValidationException()
        }
    }

    private fun parsePublishedRelease(
        rel: JSONObject,
        identity: UpdateIdentity,
        issuedAtMillis: Long
    ): UpdateRelease {
        val releaseId = requireText(rel, "releaseId", 80)
        val softwareId = requireText(rel, "softwareId", 80)
        requireValid(SLUG_PATTERN.matches(releaseId) && SLUG_PATTERN.matches(softwareId))
        requireValid(softwareId == identity.softwareId)

        val pageUrlRaw = requireText(rel, "pageUrl", 512)
        val expectedUrl = "https://${HaokeUpdateConfig.RELEASE_PAGE_HOST}/software/$softwareId/releases/$releaseId"
        requireValid(pageUrlRaw == expectedUrl)
        val parsedUri = URI(pageUrlRaw)
        requireValid(
            parsedUri.scheme == "https" &&
                parsedUri.host == HaokeUpdateConfig.RELEASE_PAGE_HOST &&
                parsedUri.port == -1 &&
                parsedUri.rawUserInfo == null &&
                parsedUri.rawQuery == null &&
                parsedUri.rawFragment == null &&
                parsedUri.rawPath == "/software/$softwareId/releases/$releaseId"
        )

        val notesObj = requireJsonObject(rel, "notes")
        val notesZh = requireSafeNotesText(notesObj, "zh", MAX_NOTES_CHARS)
        val notesEn = requireSafeNotesText(notesObj, "en", MAX_NOTES_CHARS)

        val certificateSha256 = requireText(rel, "certificateSha256", 64)
        val apkSha256 = requireText(rel, "apkSha256", 64)
        requireValid(SHA256_PATTERN.matches(certificateSha256) && SHA256_PATTERN.matches(apkSha256))
        requireValid(certificateSha256 == identity.certificateSha256)

        val abisRaw = rel.opt("abis")
        requireValid(abisRaw is JSONArray && abisRaw.length() in 1..SUPPORTED_ABIS.size)
        val abisArray = abisRaw as JSONArray
        val abiList = ArrayList<String>(abisArray.length())
        val seenAbis = HashSet<String>(abisArray.length())
        for (i in 0 until abisArray.length()) {
            val rawItem = abisArray.opt(i)
            requireValid(rawItem is String && rawItem.isNotEmpty() && rawItem.length <= 20)
            val abi = rawItem as String
            requireValid(abi in SUPPORTED_ABIS && seenAbis.add(abi))
            abiList.add(abi)
        }

        val publishedAt = StrictEncoding.parseUtcIso8601(requireText(rel, "publishedAt", 32))
        requireValid(publishedAt.epochMillis <= issuedAtMillis + MAX_CLOCK_SKEW_MILLIS)

        val versionCode = requireSafeInt(rel, "versionCode", min = 1)
        val versionName = requireText(rel, "versionName", 80)
        val sizeBytes = requireSafeInt(rel, "sizeBytes", min = 1)
        val minSdk = requireSafeInt(rel, "minSdk", min = 21).toInt()

        return UpdateRelease(
            releaseId = releaseId,
            softwareId = softwareId,
            versionCode = versionCode,
            versionName = versionName,
            publishedAtMillis = publishedAt.epochMillis,
            publishedAtCanonical = publishedAt.canonicalIso,
            notesZh = notesZh,
            notesEn = notesEn,
            pageUrl = pageUrlRaw,
            apkSha256 = apkSha256,
            certificateSha256 = certificateSha256,
            sizeBytes = sizeBytes,
            minSdk = minSdk,
            abis = abiList.toList()
        )
    }

    private fun verifyEd25519Signature(
        publicKeyBytes: ByteArray,
        payloadBytes: ByteArray,
        signatureBytes: ByteArray
    ): Boolean {
        val spec = EdDSANamedCurveTable.getByName(EdDSANamedCurveTable.ED_25519)
            ?: return false
        val publicKey = EdDSAPublicKey(EdDSAPublicKeySpec(publicKeyBytes, spec))
        val engine = EdDSAEngine(MessageDigest.getInstance(spec.hashAlgorithm))
        engine.initVerify(publicKey)
        engine.update(payloadBytes)
        return engine.verify(signatureBytes)
    }

    private fun parseStrictJsonObject(json: String): JSONObject {
        val trimmed = json.trim()
        requireValid(trimmed.startsWith("{") && trimmed.endsWith("}"))
        val tokener = JSONTokener(trimmed)
        val parsed = tokener.nextValue()
        requireValid(parsed is JSONObject && tokener.nextClean() == '\u0000')
        return parsed as JSONObject
    }

    private fun requireJsonObject(obj: JSONObject, key: String): JSONObject {
        val value = obj.opt(key)
        requireValid(value is JSONObject)
        return value as JSONObject
    }

    private fun stringOrNull(obj: JSONObject, key: String): String? {
        val value = obj.opt(key)
        return value as? String
    }

    private fun requireText(obj: JSONObject, key: String, maxChars: Int): String {
        val value = obj.opt(key)
        requireValid(value is String && value.isNotEmpty() && value.length <= maxChars)
        return value as String
    }

    private fun requireSafeNotesText(obj: JSONObject, key: String, maxChars: Int): String {
        val text = requireText(obj, key, maxChars)
        for (ch in text) {
            val disallowedControl = (ch.code < 0x20 && ch != '\n' && ch != '\r' && ch != '\t') || ch.code == 0x7F
            requireValid(!disallowedControl)
        }
        return text
    }

    private fun requireSafeInt(obj: JSONObject, key: String, min: Long): Long {
        val value = obj.opt(key)
        val numeric = when (value) {
            is Int -> value.toLong()
            is Long -> value
            else -> throw UpdateValidationException()
        }
        requireValid(numeric in min..MAX_SAFE_INTEGER)
        return numeric
    }

    private fun requireValid(condition: Boolean) {
        if (!condition) throw UpdateValidationException()
    }

    companion object {
        const val STATUS_PUBLISHED = "published"
        const val STATUS_WITHDRAWN = "withdrawn"
        const val STATUS_NONE = "none"

        const val MAX_ENVELOPE_BYTES = 65_536
        const val MAX_PAYLOAD_BYTES = 32_768
        private const val MAX_BASE64_PAYLOAD_CHARS = ((MAX_PAYLOAD_BYTES + 2) / 3) * 4
        private const val ED25519_PUBLIC_KEY_BYTES = 32
        private const val ED25519_SIGNATURE_BYTES = 64
        private const val ED25519_SIGNATURE_BASE64_CHARS = ((ED25519_SIGNATURE_BYTES + 2) / 3) * 4
        private const val MAX_NOTES_CHARS = 4_000
        private const val MAX_CLOCK_SKEW_MILLIS = 5L * 60L * 1000L
        private const val MAX_LIFETIME_MILLIS = 48L * 60L * 60L * 1000L
        private const val MAX_SAFE_INTEGER = 9_007_199_254_740_991L

        private val SLUG_PATTERN = Regex("""^[A-Za-z0-9][A-Za-z0-9_-]{0,79}$""")
        private val SHA256_PATTERN = Regex("""^[a-f0-9]{64}$""")
        private val SUPPORTED_ABIS = setOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
    }
}
