package com.aistra.hail.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OperationLogStoreTest {

    @Test
    fun rollingLogKeepsLatest50EntriesAndRoundTripsJson() {
        var list = emptyList<OperationLogEntry>()
        for (i in 1..60) {
            list = OperationLogStore.appendToList(
                existing = list,
                entry = OperationLogEntry(
                    timestampMs = 1000L * i,
                    action = if (i % 2 == 0) OperationLogStore.ACTION_FREEZE else OperationLogStore.ACTION_UNFREEZE,
                    source = OperationLogStore.SOURCE_MANUAL,
                    summary = "App $i",
                    success = i != 55
                )
            )
        }
        assertEquals(OperationLogStore.MAX_ENTRIES, list.size)
        assertEquals("App 60", list.first().summary)
        assertEquals("App 11", list.last().summary)

        val json = OperationLogStore.serialize(list)
        val restored = OperationLogStore.deserialize(json)
        assertEquals(50, restored.size)
        assertEquals("App 60", restored.first().summary)
        assertTrue(restored.first().success)
        assertFalse(restored.first { it.summary == "App 55" }.success)
    }

    @Test
    fun invalidJsonReturnsEmptyListSafely() {
        assertTrue(OperationLogStore.deserialize("not-json").isEmpty())
        assertTrue(OperationLogStore.deserialize(null).isEmpty())
    }
}
