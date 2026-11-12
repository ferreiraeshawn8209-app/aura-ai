package com.aura.ai.agent.tool

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SmsMessageDispatchPolicyTest {
    @Test
    fun `dispatches a single Android-sized part as one SMS`() {
        var single: String? = null
        var multiple: List<String>? = null

        SmsMessageDispatchPolicy.dispatch(
            parts = listOf("Hello"),
            sendSingle = { single = it },
            sendMultiple = { multiple = it },
        )

        assertEquals("Hello", single)
        assertEquals(null, multiple)
    }

    @Test
    fun `dispatches Android-sized fragments as a multipart SMS in order`() {
        var single: String? = null
        var multiple: List<String>? = null
        val fragments = listOf("first encoded fragment", "second encoded fragment")

        SmsMessageDispatchPolicy.dispatch(
            parts = fragments,
            sendSingle = { single = it },
            sendMultiple = { multiple = it },
        )

        assertEquals(null, single)
        assertEquals(fragments, multiple)
    }

    @Test
    fun `does not submit an empty fragment list`() {
        var submitted = false

        assertFailsWith<IllegalArgumentException> {
            SmsMessageDispatchPolicy.dispatch(
                parts = emptyList(),
                sendSingle = { submitted = true },
                sendMultiple = { submitted = true },
            )
        }

        assertEquals(false, submitted)
    }
}
