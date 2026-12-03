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

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection

internal object AndroidUpdateTransport {
    private const val CONNECT_TIMEOUT_MILLIS = 8_000
    private const val READ_TIMEOUT_MILLIS = 8_000
    private const val TOTAL_DEADLINE_MILLIS = 12_000L

    private val watchdog: ScheduledExecutorService =
        Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "haoke-update-watchdog").apply { isDaemon = true }
        }

    fun fetchManifest(identity: UpdateIdentity, token: UpdateCancellation): ByteArray {
        val urlText = HaokeUpdateConfig.buildFeedUrl(identity.applicationId, identity.channel)
        return fetchUrl(urlText, token)
    }

    internal fun fetchUrl(urlText: String, token: UpdateCancellation): ByteArray {
        if (token.isCancelled) {
            throw IOException("Cancelled")
        }
        val url = URL(urlText)
        if (!url.protocol.equals("https", ignoreCase = true) ||
            !url.host.equals(HaokeUpdateConfig.FEED_HOST, ignoreCase = true)
        ) {
            throw IOException("Disallowed update endpoint")
        }

        val connection = (url.openConnection() as? HttpsURLConnection)
            ?: throw IOException("HTTPS required")

        val deadlineFuture = watchdog.schedule({
            runCatching { connection.disconnect() }
        }, TOTAL_DEADLINE_MILLIS, TimeUnit.MILLISECONDS)

        token.setOnCancel {
            runCatching { connection.disconnect() }
        }

        try {
            if (token.isCancelled) {
                throw IOException("Cancelled")
            }
            connection.requestMethod = "GET"
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = CONNECT_TIMEOUT_MILLIS
            connection.readTimeout = READ_TIMEOUT_MILLIS
            // Minimal protocol headers only; no cookies, device IDs, or user metadata.
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Cache-Control", "no-cache")

            val status = connection.responseCode
            if (status != HttpsURLConnection.HTTP_OK) {
                throw IOException("Update service HTTP $status")
            }

            val contentType = connection.contentType?.substringBefore(';')?.trim()?.lowercase(Locale.US)
            if (contentType != "application/json") {
                throw IOException("Unexpected content type")
            }

            val declaredLength = connection.contentLength
            if (declaredLength > UpdateManifestVerifier.MAX_ENVELOPE_BYTES) {
                throw IOException("Oversized update envelope")
            }

            val out = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            connection.inputStream.use { input ->
                while (true) {
                    if (token.isCancelled) {
                        throw IOException("Cancelled")
                    }
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (out.size() + read > UpdateManifestVerifier.MAX_ENVELOPE_BYTES) {
                        throw IOException("Oversized update envelope")
                    }
                    out.write(buffer, 0, read)
                }
            }
            if (token.isCancelled) {
                throw IOException("Cancelled")
            }
            return out.toByteArray()
        } finally {
            deadlineFuture.cancel(false)
            token.setOnCancel(null)
            runCatching { connection.disconnect() }
        }
    }
}
