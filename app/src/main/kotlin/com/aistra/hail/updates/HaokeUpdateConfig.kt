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

internal object HaokeUpdateConfig {
    const val SOFTWARE_ID = "21a5908a4dc35e38"
    const val STABLE_PACKAGE = "com.aistra.hail"
    const val QA_PACKAGE = "com.aistra.hail.debug"
    const val CHANNEL_STABLE = "stable"
    const val CHANNEL_QA = "qa"

    // Established Haoke Hail Release APK signing certificate SHA-256 (public metadata only).
    const val STABLE_CERTIFICATE_SHA256 =
        "49b62d8bf9e37940c2035dddfec4c532931d82dc84a137a493e4c5b8f76b2202"

    // Dedicated Haoke notification Ed25519 public trust pin (public metadata only).
    const val TRUSTED_KEY_ID = "haoke-updates-000ef7a45a5a58d5"
    const val TRUSTED_PUBLIC_KEY_BASE64 = "+8cSV1C+t+6GipgPi3a2zjZ4T3W/Z+tZDKzzO4tQXOY="

    // Direct non-redirecting HTTPS endpoint host for Android v1 signed update feeds.
    const val FEED_HOST = "www.haoke.org"
    const val FEED_PATH_PREFIX = "/api/client-updates/v1/"

    // Canonical immutable release page host enforced by signed payload validation.
    const val RELEASE_PAGE_HOST = "haoke.org"

    const val PREFERENCES_NAME = "haoke_signed_updates_v1"

    fun channelForPackage(applicationId: String): String? = when (applicationId) {
        STABLE_PACKAGE -> CHANNEL_STABLE
        QA_PACKAGE -> CHANNEL_QA
        else -> null
    }

    fun isValidPairing(applicationId: String, channel: String): Boolean =
        (applicationId == STABLE_PACKAGE && channel == CHANNEL_STABLE) ||
            (applicationId == QA_PACKAGE && channel == CHANNEL_QA)

    fun buildFeedUrl(applicationId: String, channel: String): String {
        require(isValidPairing(applicationId, channel)) {
            "Unsupported application/channel pairing"
        }
        return "https://$FEED_HOST$FEED_PATH_PREFIX$applicationId/$channel"
    }

    fun trustedKeys(): Map<String, ByteArray> = mapOf(
        TRUSTED_KEY_ID to StrictEncoding.decodeBase64(TRUSTED_PUBLIC_KEY_BASE64, 32)
    )
}
