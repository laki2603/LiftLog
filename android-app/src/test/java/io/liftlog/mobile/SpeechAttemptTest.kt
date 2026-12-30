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
        assertTrue(state.retryLanguage(old))
        assertFalse(state.retryLanguage(old))
        state.end()
        assertFalse(state.owns(old))
        val next=state.start()
        assertFalse(state.owns(old))
        assertFalse(state.retryBusy(old))
        assertFalse(state.retryLanguage(old))
        assertTrue(state.retryLanguage(next))
        assertTrue(state.owns(next))
        assertTrue(state.retryBusy(next))
        state.end()
        assertFalse(state.active)
    }
    @Test fun unavailableLanguageHasUsefulExplanation(){
        assertTrue(speechFailure(13).contains("language model"))
        assertTrue(speechFailure(12).contains("does not support"))
    }
}
