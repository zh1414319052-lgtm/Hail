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

/**
 * Bounded foreground retry scheduler for settled home visits.
 * Allows at most two retries in a single foreground session: 1 minute, then 5 minutes.
 * Cancelled whenever the route leaves foreground, loses focus to a competing modal, or is disposed.
 */
internal class ForegroundRetryScheduler(
    private val scheduleDelay: (delayMillis: Long, action: () -> Unit) -> () -> Unit
) {
    private var retriesUsed = 0
    private var cancelPending: (() -> Unit)? = null

    fun resetSession() {
        cancel()
        retriesUsed = 0
    }

    fun cancel() {
        cancelPending?.invoke()
        cancelPending = null
    }

    fun scheduleAfterOutcome(result: UpdateCheckResult, onRetry: () -> Unit): Boolean {
        val delayMillis = nextDelayMillis(result) ?: return false
        cancel()
        retriesUsed += 1
        cancelPending = scheduleDelay(delayMillis) {
            cancelPending = null
            onRetry()
        }
        return true
    }

    internal fun nextDelayMillis(result: UpdateCheckResult): Long? {
        if (retriesUsed >= RETRY_DELAYS_MILLIS.size) return null
        return when (result.status) {
            UpdateCheckStatus.UNAVAILABLE,
            UpdateCheckStatus.INVALID -> RETRY_DELAYS_MILLIS[retriesUsed]
            UpdateCheckStatus.SKIPPED -> {
                val defer = result.retryAfterMillis ?: return null
                if (defer <= 0L) null else maxOf(defer, MIN_DEBOUNCE_RETRY_MILLIS)
            }
            else -> null
        }
    }

    val attemptsUsed: Int
        get() = retriesUsed

    companion object {
        val RETRY_DELAYS_MILLIS = longArrayOf(60_000L, 300_000L)
        private const val MIN_DEBOUNCE_RETRY_MILLIS = 1_000L
    }
}
