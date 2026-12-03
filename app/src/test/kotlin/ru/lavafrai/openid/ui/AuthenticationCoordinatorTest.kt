package ru.lavafrai.openid.ui

import javax.crypto.Cipher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.lavafrai.openid.models.auth.AuthenticationException
import ru.lavafrai.openid.models.auth.AuthenticationFailure
import ru.lavafrai.openid.models.pin.PinProtection

class AuthenticationCoordinatorTest {
    @Test
    fun enableAndRetryAfterCancellationAndError() = runBlocking {
        var prompt: AuthRequest? = null
        val coordinator = AuthenticationCoordinator { prompt = it }
        var saved = PinProtection.NOT_SAVED

        fun apply() = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                coordinator.confirmBiometricSelection(PinProtection.BIOMETRIC)
                saved = PinProtection.BIOMETRIC
            } catch (failure: AuthenticationException) {
                assertEquals(AuthenticationFailure.LOCKED_OUT, failure.reason)
            }
        }

        val cancelled = apply()
        val first = requireNotNull(prompt)
        assertEquals(AuthKind.ENABLE_BIOMETRIC, first.kind)
        assertNull(first.cipher)
        assertTrue(first.acceptsResult(null))
        assertEquals(PinProtection.NOT_SAVED, saved)
        coordinator.cancel()
        cancelled.join()
        assertEquals(PinProtection.NOT_SAVED, saved)
        assertNull(prompt)

        val failed = apply()
        coordinator.fail(requireNotNull(prompt), AuthenticationException(AuthenticationFailure.LOCKED_OUT))
        failed.join()
        assertEquals(PinProtection.NOT_SAVED, saved)

        val successful = apply()
        coordinator.confirm(first)
        assertTrue(successful.isActive)
        coordinator.confirm(requireNotNull(prompt))
        successful.join()
        assertEquals(PinProtection.BIOMETRIC, saved)
        assertNull(prompt)

        coordinator.confirmBiometricSelection(PinProtection.NOT_SAVED)
        assertNull(prompt)
    }

    @Test
    fun savedPinUnlockRequiresItsOwnPrompt() = runBlocking {
        var prompt: AuthRequest? = null
        val coordinator = AuthenticationCoordinator { prompt = it }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        var unlocked = false
        fun unlock() = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.authenticator(AuthKind.BIOMETRIC).authenticate(cipher)
            unlocked = true
        }

        val cancelled = unlock()
        val request = requireNotNull(prompt)
        assertSame(cipher, request.cipher)
        assertTrue(request.acceptsResult(cipher))
        assertFalse(request.acceptsResult(null))
        assertFalse(request.acceptsResult(Cipher.getInstance("AES/GCM/NoPadding")))
        coordinator.cancel()
        cancelled.join()
        assertFalse(unlocked)

        val successful = unlock()
        coordinator.confirm(requireNotNull(prompt))
        successful.join()
        assertTrue(unlocked)
    }
}
