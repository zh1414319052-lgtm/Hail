package com.aistra.hail.updates

import net.i2p.crypto.eddsa.EdDSAEngine
import net.i2p.crypto.eddsa.EdDSAPrivateKey
import net.i2p.crypto.eddsa.EdDSAPublicKey
import net.i2p.crypto.eddsa.KeyPairGenerator
import net.i2p.crypto.eddsa.spec.EdDSANamedCurveTable
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.security.KeyPair
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

class UpdateManifestVerifierTest {

    @Test
    fun configPinsVerifiedProductionIdentityAndUrlAllowlist() {
        assertEquals("21a5908a4dc35e38", HaokeUpdateConfig.SOFTWARE_ID)
        assertFalse(HaokeUpdateConfig.SOFTWARE_ID.contains("pending"))
        assertEquals("com.aistra.hail", HaokeUpdateConfig.STABLE_PACKAGE)
        assertEquals("com.aistra.hail.debug", HaokeUpdateConfig.QA_PACKAGE)
        assertEquals(64, HaokeUpdateConfig.STABLE_CERTIFICATE_SHA256.length)
        assertEquals(32, HaokeUpdateConfig.trustedKeys()[HaokeUpdateConfig.TRUSTED_KEY_ID]?.size)
        assertEquals(
            "https://www.haoke.org/api/client-updates/v1/com.aistra.hail/stable",
            HaokeUpdateConfig.buildFeedUrl("com.aistra.hail", "stable")
        )
        assertTrue(
            HaokeUpdateController.isAllowedReleasePageUrl(
                "https://haoke.org/software/21a5908a4dc35e38/releases/hail-haoke-1110-4"
            )
        )
        assertFalse(
            HaokeUpdateController.isAllowedReleasePageUrl(
                "https://haoke.org/software/21a5908a4dc35e38/releases/hail-haoke-1110-4?x=1"
            )
        )
        assertFalse(
            HaokeUpdateController.isAllowedReleasePageUrl(
                "https://evil.example/software/21a5908a4dc35e38/releases/hail-haoke-1110-4"
            )
        )
    }

    @Test
    fun verifiesValidPublishedNoneAndWithdrawnEnvelopes() {
        val kp = generateKeyPair()
        val verifier = UpdateManifestVerifier(mapOf(TEST_KEY_ID to publicKeyBytes(kp)))
        val identity = stableIdentity(versionCode = 38L)

        val published = verifier.verify(signEnvelope(kp, publishedPayload()), identity, NOW_MILLIS)
        assertEquals(UpdateManifestVerifier.STATUS_PUBLISHED, published.status)
        assertEquals(1L, published.revision)
        assertNotNull(published.release)
        val publishedRelease = published.release!!
        assertEquals(39L, publishedRelease.versionCode)
        assertEquals("中文更新说明", publishedRelease.localizedNotes(Locale.SIMPLIFIED_CHINESE))
        assertEquals("English release notes", publishedRelease.localizedNotes(Locale.ENGLISH))
        assertTrue(publishedRelease.isCompatible(identity))

        val none = verifier.verify(signEnvelope(kp, nonPublishedPayload("none", revision = 0L)), identity, NOW_MILLIS)
        assertEquals(UpdateManifestVerifier.STATUS_NONE, none.status)
        assertEquals(0L, none.revision)
        assertNull(none.release)

        val withdrawn = verifier.verify(
            signEnvelope(kp, nonPublishedPayload("withdrawn", revision = 2L)),
            identity,
            NOW_MILLIS
        )
        assertEquals(UpdateManifestVerifier.STATUS_WITHDRAWN, withdrawn.status)
        assertEquals(2L, withdrawn.revision)
        assertNull(withdrawn.release)
    }

    @Test
    fun rejectsTamperedForeignChannelCertExpiredAndMalformedPayloads() {
        val kp = generateKeyPair()
        val wrongKp = generateKeyPair()
        val verifier = UpdateManifestVerifier(mapOf(TEST_KEY_ID to publicKeyBytes(kp)))
        val identity = stableIdentity(versionCode = 38L)

        // Tampered signature / payload bytes
        val validEnv = JSONObject(String(signEnvelope(kp, publishedPayload()), Charsets.UTF_8))
        val rawPayload = StrictEncoding.decodeBase64(validEnv.getString("payload"), 32_768)
        rawPayload[rawPayload.lastIndex - 1] = ' '.code.toByte()
        validEnv.put("payload", StrictEncoding.encodeBase64(rawPayload))
        assertRejected(verifier, validEnv.toString().toByteArray(Charsets.UTF_8), identity)

        // Wrong signing key
        assertRejected(verifier, signEnvelope(wrongKp, publishedPayload()), identity)

        // Unknown keyId
        assertRejected(verifier, signEnvelope(kp, publishedPayload(), keyId = "unknown-key"), identity)

        // Foreign product softwareId (product A cannot accept product B)
        assertRejected(verifier, signEnvelope(kp, publishedPayload(softwareId = "otherproduct1234")), identity)

        // Foreign package or channel mismatch (stable cannot accept qa)
        assertRejected(verifier, signEnvelope(kp, publishedPayload(applicationId = "com.other.app")), identity)
        assertRejected(verifier, signEnvelope(kp, publishedPayload(channel = "qa")), identity)

        // Wrong signing certificate SHA-256
        assertRejected(verifier, signEnvelope(kp, publishedPayload(certSha256 = "0".repeat(64))), identity)

        // Expired manifest & excessive >48h lifetime & future issuedAt beyond 5min skew
        assertRejected(
            verifier,
            signEnvelope(kp, publishedPayload(issuedAt = "2026-12-01T00:00:00Z", expiresAt = "2026-12-02T00:00:00Z")),
            identity
        )
        assertRejected(
            verifier,
            signEnvelope(kp, publishedPayload(issuedAt = "2026-12-03T10:00:00Z", expiresAt = "2026-12-05T11:00:00Z")),
            identity
        )
        assertRejected(
            verifier,
            signEnvelope(kp, publishedPayload(issuedAt = "2026-12-03T12:10:00Z", expiresAt = "2026-12-04T12:00:00Z")),
            identity
        )

        // None status with non-zero revision must be rejected
        assertRejected(verifier, signEnvelope(kp, nonPublishedPayload("none", revision = 1L)), identity)

        // Withdrawn with non-null release must be rejected
        val badWithdrawn = publishedPayload().apply { put("status", "withdrawn") }
        assertRejected(verifier, signEnvelope(kp, badWithdrawn), identity)

        // Tampered pageUrl host or query
        assertRejected(
            verifier,
            signEnvelope(kp, publishedPayload(pageUrl = "https://evil.example/software/${HaokeUpdateConfig.SOFTWARE_ID}/releases/hail-haoke-1110-4")),
            identity
        )
        assertRejected(
            verifier,
            signEnvelope(kp, publishedPayload(pageUrl = "https://haoke.org/software/${HaokeUpdateConfig.SOFTWARE_ID}/releases/hail-haoke-1110-4?q=1")),
            identity
        )

        // Control character inside notes must be rejected
        assertRejected(verifier, signEnvelope(kp, publishedPayload(notesZh = "恶意\u0007控制字符")), identity)

        // Oversized envelope
        assertRejected(verifier, ByteArray(UpdateManifestVerifier.MAX_ENVELOPE_BYTES + 1) { ' '.code.toByte() }, identity)
    }

    @Test
    fun contentDigestIgnoresRenewedTimestampsButDetectsBusinessFieldChange() {
        val kp = generateKeyPair()
        val verifier = UpdateManifestVerifier(mapOf(TEST_KEY_ID to publicKeyBytes(kp)))
        val identity = stableIdentity(versionCode = 38L)

        val m1 = verifier.verify(
            signEnvelope(kp, publishedPayload(issuedAt = "2026-12-03T10:40:00Z", expiresAt = "2026-12-04T10:40:00Z")),
            identity,
            NOW_MILLIS
        )
        val m2 = verifier.verify(
            signEnvelope(kp, publishedPayload(issuedAt = "2026-12-03T11:40:00Z", expiresAt = "2026-12-04T11:40:00Z")),
            identity,
            NOW_MILLIS
        )
        val m3 = verifier.verify(
            signEnvelope(kp, publishedPayload(notesZh = "被静默替换的说明")),
            identity,
            NOW_MILLIS
        )
        assertEquals(m1.contentDigest, m2.contentDigest)
        assertNotEquals(m1.contentDigest, m3.contentDigest)
    }

    private fun assertRejected(verifier: UpdateManifestVerifier, bytes: ByteArray, identity: UpdateIdentity) {
        try {
            verifier.verify(bytes, identity, NOW_MILLIS)
            fail("Expected UpdateValidationException")
        } catch (_: UpdateValidationException) {
            // Expected
        }
    }

    companion object {
        const val TEST_KEY_ID = "haoke-test-key-1"
        val NOW_MILLIS = StrictEncoding.parseUtcIso8601("2026-12-03T12:00:00Z").epochMillis

        fun generateKeyPair(): KeyPair {
            val gen = KeyPairGenerator()
            gen.initialize(EdDSANamedCurveTable.getByName(EdDSANamedCurveTable.ED_25519), SecureRandom())
            return gen.generateKeyPair()
        }

        fun publicKeyBytes(kp: KeyPair): ByteArray = (kp.public as EdDSAPublicKey).abyte

        internal fun stableIdentity(
            versionCode: Long = 38L,
            sdkInt: Int = 34,
            abis: List<String> = listOf("arm64-v8a", "armeabi-v7a")
        ): UpdateIdentity = UpdateIdentity(
            softwareId = HaokeUpdateConfig.SOFTWARE_ID,
            applicationId = HaokeUpdateConfig.STABLE_PACKAGE,
            channel = HaokeUpdateConfig.CHANNEL_STABLE,
            versionCode = versionCode,
            certificateSha256 = HaokeUpdateConfig.STABLE_CERTIFICATE_SHA256,
            sdkInt = sdkInt,
            supportedAbis = abis
        )

        fun publishedPayload(
            revision: Long = 1L,
            versionCode: Long = 39L,
            versionName: String = "1.11.0-haoke.4",
            softwareId: String = HaokeUpdateConfig.SOFTWARE_ID,
            applicationId: String = HaokeUpdateConfig.STABLE_PACKAGE,
            channel: String = HaokeUpdateConfig.CHANNEL_STABLE,
            certSha256: String = HaokeUpdateConfig.STABLE_CERTIFICATE_SHA256,
            issuedAt: String = "2026-12-03T11:00:00Z",
            expiresAt: String = "2026-12-04T11:00:00Z",
            minSdk: Int = 23,
            abis: List<String> = listOf("arm64-v8a", "armeabi-v7a"),
            notesZh: String = "中文更新说明",
            notesEn: String = "English release notes",
            releaseId: String = "hail-haoke-1110-4",
            pageUrl: String = "https://haoke.org/software/$softwareId/releases/$releaseId"
        ): JSONObject = JSONObject().apply {
            put("schemaVersion", 1)
            put("applicationId", applicationId)
            put("channel", channel)
            put("revision", revision)
            put("issuedAt", issuedAt)
            put("expiresAt", expiresAt)
            put("status", UpdateManifestVerifier.STATUS_PUBLISHED)
            put("release", JSONObject().apply {
                put("releaseId", releaseId)
                put("softwareId", softwareId)
                put("versionCode", versionCode)
                put("versionName", versionName)
                put("publishedAt", "2026-12-03T10:30:00Z")
                put("notes", JSONObject().apply {
                    put("zh", notesZh)
                    put("en", notesEn)
                })
                put("pageUrl", pageUrl)
                put("apkSha256", "a".repeat(64))
                put("certificateSha256", certSha256)
                put("sizeBytes", 24_000_000L)
                put("minSdk", minSdk)
                put("abis", JSONArray(abis))
            })
        }

        fun nonPublishedPayload(
            status: String,
            revision: Long,
            issuedAt: String = "2026-12-03T11:00:00Z",
            expiresAt: String = "2026-12-04T11:00:00Z"
        ): JSONObject = JSONObject().apply {
            put("schemaVersion", 1)
            put("applicationId", HaokeUpdateConfig.STABLE_PACKAGE)
            put("channel", HaokeUpdateConfig.CHANNEL_STABLE)
            put("revision", revision)
            put("issuedAt", issuedAt)
            put("expiresAt", expiresAt)
            put("status", status)
            put("release", JSONObject.NULL)
        }

        fun signEnvelope(kp: KeyPair, payloadObj: JSONObject, keyId: String = TEST_KEY_ID): ByteArray {
            val payloadBytes = payloadObj.toString().toByteArray(Charsets.UTF_8)
            val spec = EdDSANamedCurveTable.getByName(EdDSANamedCurveTable.ED_25519)
            val engine = EdDSAEngine(MessageDigest.getInstance(spec.hashAlgorithm))
            engine.initSign(kp.private as EdDSAPrivateKey)
            engine.update(payloadBytes)
            val sigBytes = engine.sign()
            val env = JSONObject().apply {
                put("algorithm", "Ed25519")
                put("keyId", keyId)
                put("payload", StrictEncoding.encodeBase64(payloadBytes))
                put("signature", StrictEncoding.encodeBase64(sigBytes))
            }
            return env.toString().toByteArray(Charsets.UTF_8)
        }
    }
}
