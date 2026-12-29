package io.liftlog.mobile

import org.junit.Assert.*
import org.junit.Test

class SpeechAttemptTest {
    @Test fun oneRetryAndStaleCallbackIgnored(){
        val state=SpeechAttempt()
        val old=state.start()
        assertTrue(state.owns(old))
        assertTrue(state.retryBusy(old))
        assertFalse(state.retryBusy(old))
        state.end()
        assertFalse(state.owns(old))
        val next=state.start()
        assertFalse(state.owns(old))
        assertFalse(state.retryBusy(old))
        assertTrue(state.owns(next))
        assertTrue(state.retryBusy(next))
        state.end()
        assertFalse(state.active)
    }
}
