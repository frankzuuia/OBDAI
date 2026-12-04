package com.frkqr.obdai

import com.frkqr.obdai.hardware.ScannerNameHeuristics
import com.frkqr.obdai.network.SignUpOutcome
import com.frkqr.obdai.network.SupabaseMultiTenantPortalClient
import com.frkqr.obdai.voice.AndroidSpeechRecognizerTranscriber
import com.frkqr.obdai.voice.sanitizeForNaturalSpanishTts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoScannerDiscoveryAndAuthTest {

    @Test
    fun `scanner heuristics score real OBD adapters high and consumer headphones low`() {
        assertTrue(ScannerNameHeuristics.hasKnownObdName("Vgate iCar Pro BLE"))
        assertTrue(ScannerNameHeuristics.hasKnownObdName("OBDII"))
        assertTrue(ScannerNameHeuristics.hasKnownObdName("vLinker MC+"))
        assertFalse(ScannerNameHeuristics.hasKnownObdName("AirPods Pro"))

        val obdBleScore = ScannerNameHeuristics.scoreObdCandidate(
            name = "Vgate iCar Pro",
            hasKnownObdBleUuid = true
        )
        val usbScore = ScannerNameHeuristics.scoreObdCandidate(
            name = "FT232R USB UART",
            isUsbSerial = true
        )
        val audioScore = ScannerNameHeuristics.scoreObdCandidate(name = "JBL Flip 6")

        assertTrue(obdBleScore >= 90)
        assertTrue(usbScore >= 90)
        assertTrue(audioScore < 30)
    }

    @Test
    fun `supabase portal parses PKCE code, implicit fragment tokens, and OAuth errors cleanly`() {
        val pkce = SupabaseMultiTenantPortalClient.parseOAuthCallbackUri(
            "com.frkqr.obdai://auth-callback?code=pkce_code_999"
        )
        assertEquals("pkce_code_999", pkce.authCode)

        val implicit = SupabaseMultiTenantPortalClient.parseOAuthCallbackUri(
            "com.frkqr.obdai://auth-callback#access_token=jwt_abc&refresh_token=ref_xyz"
        )
        assertEquals("jwt_abc", implicit.accessToken)
        assertEquals("ref_xyz", implicit.refreshToken)

        val denied = SupabaseMultiTenantPortalClient.parseOAuthCallbackUri(
            "com.frkqr.obdai://auth-callback?error=access_denied&error_description=User+cancelled"
        )
        assertEquals("User cancelled", denied.errorDescription)
    }

    @Test
    fun `google OAuth authorize URL includes PKCE S256 challenge and native callback scheme`() {
        val verifier = SupabaseMultiTenantPortalClient.generatePkceCodeVerifier()
        val challenge = SupabaseMultiTenantPortalClient.computePkceS256Challenge(verifier)
        val client = SupabaseMultiTenantPortalClient("https://example.supabase.co", "pk_test")
        val url = client.buildGoogleOAuthAuthorizeUrl(challenge)

        assertTrue(url.startsWith("https://example.supabase.co/auth/v1/authorize?"))
        assertTrue(url.contains("provider=google"))
        assertTrue(url.contains("code_challenge_method=s256"))
        assertTrue(url.contains("com.frkqr.obdai%3A%2F%2Fauth-callback"))
    }

    @Test
    fun `signUp response handles both immediate session and email confirmation pending without crashing`() {
        val pendingJson = """{"id":"usr-123","email":"fran@obdai.frkqr.com"}"""
        val pending = SupabaseMultiTenantPortalClient.parseSignUpResponse(
            rawJson = pendingJson,
            fallbackEmail = "fran@obdai.frkqr.com"
        )
        assertTrue(pending is SignUpOutcome.PendingEmailConfirmation)
        assertEquals("fran@obdai.frkqr.com", (pending as SignUpOutcome.PendingEmailConfirmation).email)

        val authedJson = """{"access_token":"tok_1","refresh_token":"ref_1","user":{"id":"usr-456","email":"fran@obdai.frkqr.com"}}"""
        val authed = SupabaseMultiTenantPortalClient.parseSignUpResponse(
            rawJson = authedJson,
            fallbackEmail = "fran@obdai.frkqr.com"
        )
        assertTrue(authed is SignUpOutcome.Authenticated)
        assertEquals("tok_1", (authed as SignUpOutcome.Authenticated).session.accessToken)
    }

    @Test
    fun `signUp path points redirect_to to obdai_frkqr_com confirmed page and never localhost`() {
        val path = SupabaseMultiTenantPortalClient.buildSignUpPath()
        assertTrue(path.startsWith("/auth/v1/signup?redirect_to="))
        assertTrue(path.contains("obdai.frkqr.com"))
        assertFalse(path.contains("localhost"))
    }

    @Test
    fun `TTS sanitizer strips markdown symbols cleanly and SpeechRecognizer errors map to Spanish`() {
        val cleaned = sanitizeForNaturalSpanishTts("## **Paso 1:** Revisa la `bobina` _dos_.")
        assertEquals("Paso 1: Revisa la bobina dos.", cleaned)
        assertTrue(AndroidSpeechRecognizerTranscriber.describeSpeechErrorEs(9).contains("Micrófono"))
        assertEquals(
            "Manual_de_Taller_2024.pdf",
            SupabaseMultiTenantPortalClient.sanitizeStorageFileName("Manual de Taller:2024.pdf")
        )
    }
}
