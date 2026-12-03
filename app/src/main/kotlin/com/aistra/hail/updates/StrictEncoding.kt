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

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.util.Locale

internal object StrictEncoding {
    private const val BASE64_ALPHABET =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    private val BASE64_DECODE = IntArray(128) { -1 }.apply {
        for (i in BASE64_ALPHABET.indices) {
            this[BASE64_ALPHABET[i].code] = i
        }
    }

    private val UTC_ISO_8601_PATTERN =
        Regex("""^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2}):(\d{2})(?:\.(\d{1,6}))?Z$""")

    private val HEX_CHARS = "0123456789abcdef".toCharArray()

    fun decodeUtf8Strict(bytes: ByteArray): String {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return decoder.decode(ByteBuffer.wrap(bytes)).toString()
    }

    fun encodeBase64(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val out = StringBuilder(((bytes.size + 2) / 3) * 4)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i++].toInt() and 0xFF
            val hasB1 = i < bytes.size
            val b1 = if (hasB1) bytes[i++].toInt() and 0xFF else 0
            val hasB2 = i < bytes.size
            val b2 = if (hasB2) bytes[i++].toInt() and 0xFF else 0

            val triple = (b0 shl 16) or (b1 shl 8) or b2
            out.append(BASE64_ALPHABET[(triple ushr 18) and 0x3F])
            out.append(BASE64_ALPHABET[(triple ushr 12) and 0x3F])
            out.append(if (hasB1) BASE64_ALPHABET[(triple ushr 6) and 0x3F] else '=')
            out.append(if (hasB2) BASE64_ALPHABET[triple and 0x3F] else '=')
        }
        return out.toString()
    }

    /**
     * Strictly decodes standard padded RFC 4648 Base64 without whitespace or non-canonical trailing bits.
     */
    fun decodeBase64(text: String, maxBytes: Int): ByteArray {
        val maxEncodedLength = ((maxBytes + 2) / 3) * 4
        if (text.isEmpty() || text.length > maxEncodedLength || text.length % 4 != 0) {
            throw IllegalArgumentException("Invalid base64 length")
        }
        val padding = when {
            text.endsWith("==") -> 2
            text.endsWith("=") -> 1
            else -> 0
        }
        val decodedLength = (text.length / 4) * 3 - padding
        if (decodedLength <= 0 || decodedLength > maxBytes) {
            throw IllegalArgumentException("Invalid base64 decoded length")
        }

        val out = ByteArray(decodedLength)
        var outIndex = 0
        var i = 0
        while (i < text.length) {
            val c0 = decodeBase64Char(text[i])
            val c1 = decodeBase64Char(text[i + 1])
            val isLastGroup = i + 4 == text.length
            val ch2 = text[i + 2]
            val ch3 = text[i + 3]

            if (ch2 == '=' && ch3 == '=') {
                if (!isLastGroup || (c1 and 0x0F) != 0) {
                    throw IllegalArgumentException("Invalid base64 padding")
                }
                out[outIndex++] = ((c0 shl 2) or (c1 ushr 4)).toByte()
            } else if (ch3 == '=') {
                if (!isLastGroup) {
                    throw IllegalArgumentException("Invalid base64 padding")
                }
                val c2 = decodeBase64Char(ch2)
                if ((c2 and 0x03) != 0) {
                    throw IllegalArgumentException("Invalid base64 trailing bits")
                }
                out[outIndex++] = ((c0 shl 2) or (c1 ushr 4)).toByte()
                out[outIndex++] = (((c1 and 0x0F) shl 4) or (c2 ushr 2)).toByte()
            } else {
                val c2 = decodeBase64Char(ch2)
                val c3 = decodeBase64Char(ch3)
                out[outIndex++] = ((c0 shl 2) or (c1 ushr 4)).toByte()
                out[outIndex++] = (((c1 and 0x0F) shl 4) or (c2 ushr 2)).toByte()
                out[outIndex++] = (((c2 and 0x03) shl 6) or c3).toByte()
            }
            i += 4
        }

        if (outIndex != decodedLength || encodeBase64(out) != text) {
            throw IllegalArgumentException("Non-canonical base64")
        }
        return out
    }

    private fun decodeBase64Char(ch: Char): Int {
        val code = ch.code
        if (code >= BASE64_DECODE.size) {
            throw IllegalArgumentException("Non-ASCII base64 character")
        }
        val value = BASE64_DECODE[code]
        if (value < 0) {
            throw IllegalArgumentException("Invalid base64 character")
        }
        return value
    }

    data class ParsedUtcTimestamp(
        val epochMillis: Long,
        val canonicalIso: String
    )

    /**
     * Strictly parses UTC ISO-8601 timestamps (YYYY-MM-DDTHH:MM:SS(.ffffff)?Z) on API 23+ without rollover.
     */
    fun parseUtcIso8601(text: String): ParsedUtcTimestamp {
        if (text.length > 32) {
            throw IllegalArgumentException("Timestamp too long")
        }
        val match = UTC_ISO_8601_PATTERN.matchEntire(text)
            ?: throw IllegalArgumentException("Invalid UTC timestamp format")

        val year = match.groupValues[1].toInt()
        val month = match.groupValues[2].toInt()
        val day = match.groupValues[3].toInt()
        val hour = match.groupValues[4].toInt()
        val minute = match.groupValues[5].toInt()
        val second = match.groupValues[6].toInt()
        val fraction = match.groupValues[7]

        if (year < 1970 || year > 9999) {
            throw IllegalArgumentException("Year out of range")
        }
        if (month !in 1..12) {
            throw IllegalArgumentException("Month out of range")
        }
        val maxDay = daysInMonth(year, month)
        if (day !in 1..maxDay) {
            throw IllegalArgumentException("Day out of range")
        }
        if (hour !in 0..23 || minute !in 0..59 || second !in 0..59) {
            throw IllegalArgumentException("Time component out of range")
        }

        val days = daysSinceUnixEpoch(year, month, day)
        val millisInDay = ((hour * 3600L) + (minute * 60L) + second) * 1000L
        val subSecondMillis = if (fraction.isEmpty()) {
            0L
        } else {
            fraction.padEnd(3, '0').substring(0, 3).toLong()
        }
        val epochMillis = days * 86_400_000L + millisInDay + subSecondMillis

        val canonicalFraction = fraction.trimEnd('0')
        val canonicalIso = if (canonicalFraction.isEmpty()) {
            String.format(
                Locale.US,
                "%04d-%02d-%02dT%02d:%02d:%02dZ",
                year, month, day, hour, minute, second
            )
        } else {
            String.format(
                Locale.US,
                "%04d-%02d-%02dT%02d:%02d:%02d.%sZ",
                year, month, day, hour, minute, second, canonicalFraction
            )
        }
        return ParsedUtcTimestamp(epochMillis, canonicalIso)
    }

    private fun isLeapYear(year: Int): Boolean =
        (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

    private fun daysInMonth(year: Int, month: Int): Int = when (month) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if (isLeapYear(year)) 29 else 28
        else -> 0
    }

    // Howard Hinnant civil-from-days formula (UTC proleptic Gregorian calendar).
    private fun daysSinceUnixEpoch(year: Int, month: Int, day: Int): Long {
        val y = (year - if (month <= 2) 1 else 0).toLong()
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val m = month.toLong()
        val doy = (153 * (m + if (m > 2) -3 else 9) + 2) / 5 + day - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146_097 + doe - 719_468
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val out = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            out[i * 2] = HEX_CHARS[v ushr 4]
            out[i * 2 + 1] = HEX_CHARS[v and 0x0F]
        }
        return String(out)
    }
}
