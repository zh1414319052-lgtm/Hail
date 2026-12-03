package com.aistra.hail.updates

import com.aistra.hail.updates.UpdateManifestVerifierTest.Companion.NOW_MILLIS
import com.aistra.hail.updates.UpdateManifestVerifierTest.Companion.TEST_KEY_ID
import com.aistra.hail.updates.UpdateManifestVerifierTest.Companion.generateKeyPair
import com.aistra.hail.updates.UpdateManifestVerifierTest.Companion.nonPublishedPayload
import com.aistra.hail.updates.UpdateManifestVerifierTest.Companion.publicKeyBytes
import com.aistra.hail.updates.UpdateManifestVerifierTest.Companion.publishedPayload
import com.aistra.hail.updates.UpdateManifestVerifierTest.Companion.signEnvelope
import com.aistra.hail.updates.UpdateManifestVerifierTest.Companion.stableIdentity
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class HaokeUpdateClientTest {

    private class MemoryStore : UpdateStore {
        val data = HashMap<String, String>()
        var failWrite = false

        override fun read(key: String): String? = data[key]

        override fun write(key: String, value: String) {
            if (failWrite) throw IOException("Disk full")
            data[key] = value
        }
    }

    @Test
    fun automaticDebounceManualBypassAndLegacyLastAttemptMigration() {
        val kp = generateKeyPair()
        val verifier = UpdateManifestVerifier(mapOf(TEST_KEY_ID to publicKeyBytes(kp)))
        val identity = stableIdentity(versionCode = 38L)
        val store = MemoryStore()
        var now = NOW_MILLIS
        val fetches = AtomicInteger(0)

        val feedRev1 = signEnvelope(kp, publishedPayload(revision = 1L, versionCode = 39L))
        val manifest1 = verifier.verify(feedRev1, identity, now)
        store.data[identity.storageKey] = JSONObject().apply {
            put("lastAttempt", now - 10_000L)
            put("revision", 1L)
            put("digest", manifest1.contentDigest)
            put("maxVersionCode", 39L)
            put("ignoredVersion", 39L)
        }.toString()

        val client = HaokeUpdateClient(
            identity = identity,
            verifier = verifier,
            store = store,
            fetcher = {
                fetches.incrementAndGet()
                feedRev1
            },
            clock = { now }
        )

        val first = client.check(manual = false)
        assertEquals(UpdateCheckStatus.SKIPPED, first.status)
        assertNull(first.retryAfterMillis)
        assertEquals(1, fetches.get())
        val migrated = JSONObject(store.data[identity.storageKey]!!)
        assertFalse(migrated.has("lastAttempt"))
        assertEquals(1L, migrated.getLong("revision"))
        assertEquals(39L, migrated.getLong("ignoredVersion"))

        now += 15_000L
        val debounced = client.check(manual = false)
        assertEquals(UpdateCheckStatus.SKIPPED, debounced.status)
        assertEquals(45_000L, debounced.retryAfterMillis)
        assertEquals(1, fetches.get())

        val manual = client.check(manual = true)
        assertEquals(UpdateCheckStatus.AVAILABLE, manual.status)
        assertEquals(39L, manual.release?.versionCode)
        assertEquals(2, fetches.get())
    }

    @Test
    fun presentationBoundaryAcknowledgementRollbackLaterIgnoreAndNewerVersion() {
        val kp = generateKeyPair()
        val verifier = UpdateManifestVerifier(mapOf(TEST_KEY_ID to publicKeyBytes(kp)))
        val identity = stableIdentity(versionCode = 38L)
        val store = MemoryStore()
        var now = NOW_MILLIS
        var payload = signEnvelope(kp, publishedPayload(revision = 1L, versionCode = 39L))

        val client = HaokeUpdateClient(
            identity = identity,
            verifier = verifier,
            store = store,
            fetcher = { payload },
            clock = { now }
        )

        val check1 = client.check(manual = false)
        assertEquals(UpdateCheckStatus.AVAILABLE, check1.status)

        var threw = false
        try {
            client.present(check1, automatic = true, canPresent = { true }, show = {
                throw IllegalStateException("Window detached")
            })
        } catch (_: IllegalStateException) {
            threw = true
        }
        assertTrue(threw)
        assertFalse(JSONObject(store.data[identity.storageKey]!!).has("promptedVersion"))

        store.failWrite = true
        var shown = false
        assertFalse(client.present(check1, automatic = true, canPresent = { true }, show = { shown = true }))
        assertFalse(shown)
        store.failWrite = false

        assertTrue(client.present(check1, automatic = true, canPresent = { true }, show = { shown = true }))
        assertTrue(shown)
        now += 61_000L
        val afterDismiss = client.check(manual = false)
        assertEquals(UpdateCheckStatus.SKIPPED, afterDismiss.status)
        assertNull(afterDismiss.retryAfterMillis)

        assertTrue(client.snooze(check1.release!!))
        now += 22L * 60L * 60L * 1000L
        assertEquals(UpdateCheckStatus.SKIPPED, client.check(manual = false).status)

        now += 3L * 60L * 60L * 1000L
        payload = signEnvelope(
            kp,
            publishedPayload(
                revision = 1L,
                versionCode = 39L,
                issuedAt = "2026-12-04T12:00:00Z",
                expiresAt = "2026-12-05T12:00:00Z"
            )
        )
        val afterSnooze = client.check(manual = false)
        assertEquals(UpdateCheckStatus.AVAILABLE, afterSnooze.status)

        assertTrue(client.ignore(afterSnooze.release!!))
        now += 70_000L
        assertEquals(UpdateCheckStatus.SKIPPED, client.check(manual = false).status)

        payload = signEnvelope(
            kp,
            publishedPayload(
                revision = 2L,
                versionCode = 40L,
                versionName = "1.11.0-haoke.5",
                releaseId = "hail-haoke-1110-5",
                issuedAt = "2026-12-04T12:00:00Z",
                expiresAt = "2026-12-05T12:00:00Z"
            )
        )
        now += 70_000L
        val newer = client.check(manual = false)
        assertEquals(UpdateCheckStatus.AVAILABLE, newer.status)
        assertEquals(40L, newer.release?.versionCode)
    }

    @Test
    fun enforcesRollbackSameRevisionTamperWithdrawalIncompatibleAndCorruptStore() {
        val kp = generateKeyPair()
        val verifier = UpdateManifestVerifier(mapOf(TEST_KEY_ID to publicKeyBytes(kp)))
        val identity = stableIdentity(versionCode = 38L, sdkInt = 28, abis = listOf("arm64-v8a"))
        val store = MemoryStore()
        var now = NOW_MILLIS
        var payload = signEnvelope(kp, publishedPayload(revision = 2L, versionCode = 40L))

        val client = HaokeUpdateClient(
            identity = identity,
            verifier = verifier,
            store = store,
            fetcher = { payload },
            clock = { now }
        )

        assertEquals(UpdateCheckStatus.AVAILABLE, client.check(manual = true).status)

        // Revision rollback rejected even for manual check
        payload = signEnvelope(kp, publishedPayload(revision = 1L, versionCode = 40L))
        assertEquals(UpdateCheckStatus.INVALID, client.check(manual = true).status)

        // Same revision with changed business content rejected
        payload = signEnvelope(kp, publishedPayload(revision = 2L, versionCode = 40L, notesZh = "篡改内容"))
        assertEquals(UpdateCheckStatus.INVALID, client.check(manual = true).status)

        // VersionCode rollback at higher revision rejected
        payload = signEnvelope(kp, publishedPayload(revision = 3L, versionCode = 39L))
        assertEquals(UpdateCheckStatus.INVALID, client.check(manual = true).status)

        // Withdrawn clears candidate and reports CURRENT
        payload = signEnvelope(kp, nonPublishedPayload("withdrawn", revision = 3L))
        val withdrawn = client.check(manual = true)
        assertEquals(UpdateCheckStatus.CURRENT, withdrawn.status)
        assertNull(withdrawn.release)

        // Incompatible device returns INCOMPATIBLE
        payload = signEnvelope(kp, publishedPayload(revision = 4L, versionCode = 41L, minSdk = 33))
        assertEquals(UpdateCheckStatus.INCOMPATIBLE, client.check(manual = true).status)

        // Corrupt persisted state fails closed
        store.data[identity.storageKey] = "{not-valid-json"
        assertEquals(UpdateCheckStatus.UNAVAILABLE, client.check(manual = true).status)
    }

    @Test
    fun singleFlightPromotesAutomaticToManualAndCancelsPureAutomatic() {
        val kp = generateKeyPair()
        val verifier = UpdateManifestVerifier(mapOf(TEST_KEY_ID to publicKeyBytes(kp)))
        val identity = stableIdentity(versionCode = 38L)
        val store = MemoryStore()
        val fetchStarted = CountDownLatch(1)
        val allowFinish = CountDownLatch(1)
        val fetches = AtomicInteger(0)

        val client = HaokeUpdateClient(
            identity = identity,
            verifier = verifier,
            store = store,
            fetcher = {
                fetches.incrementAndGet()
                fetchStarted.countDown()
                allowFinish.await(5, TimeUnit.SECONDS)
                signEnvelope(kp, publishedPayload(revision = 1L, versionCode = 39L))
            },
            clock = { NOW_MILLIS }
        )

        val autoResult = AtomicReference<UpdateCheckResult>()
        val manualResult = AtomicReference<UpdateCheckResult>()

        val tAuto = Thread { autoResult.set(client.check(manual = false)) }
        tAuto.start()
        assertTrue(fetchStarted.await(5, TimeUnit.SECONDS))

        val tManual = Thread { manualResult.set(client.check(manual = true)) }
        tManual.start()
        Thread.sleep(50)

        // Because manual joined, cancelAutomatic() must NOT cancel the promoted flight.
        client.cancelAutomatic()
        allowFinish.countDown()
        tAuto.join(5_000)
        tManual.join(5_000)

        assertEquals(1, fetches.get())
        assertEquals(UpdateCheckStatus.AVAILABLE, manualResult.get().status)
        assertEquals(UpdateCheckStatus.AVAILABLE, autoResult.get().status)
    }

    @Test
    fun boundedForegroundRetrySchedulerEnforcesTwoRetriesAndCancellation() {
        val scheduledDelays = mutableListOf<Long>()
        val pendingActions = mutableListOf<() -> Unit>()
        var cancelledCount = 0

        val scheduler = ForegroundRetryScheduler { delayMillis, action ->
            scheduledDelays.add(delayMillis)
            pendingActions.add(action)
            ({ cancelledCount += 1 })
        }

        val failed = UpdateCheckResult(UpdateCheckStatus.UNAVAILABLE)
        assertTrue(scheduler.scheduleAfterOutcome(failed) {})
        assertTrue(scheduler.scheduleAfterOutcome(failed) {})
        assertFalse(scheduler.scheduleAfterOutcome(failed) {})
        assertEquals(listOf(60_000L, 300_000L), scheduledDelays)
        assertEquals(2, scheduler.attemptsUsed)

        scheduler.cancel()
        assertTrue(cancelledCount >= 2)

        scheduler.resetSession()
        assertEquals(0, scheduler.attemptsUsed)
        assertTrue(scheduler.scheduleAfterOutcome(UpdateCheckResult(UpdateCheckStatus.SKIPPED, retryAfterMillis = 12_000L)) {})
        assertEquals(12_000L, scheduledDelays.last())
    }
}
