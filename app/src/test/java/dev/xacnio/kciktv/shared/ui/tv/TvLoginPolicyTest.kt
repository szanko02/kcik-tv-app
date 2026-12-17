package dev.xacnio.kciktv.shared.ui.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvLoginPolicyTest {

    @Test
    fun parseTvLinkUri_extractsPayloadFromKickWebAndCustomSchemeUris() {
        assertEquals(
            TvLoginPolicy.TvLinkPayload(uuid = "uuid-123", code = "654321"),
            TvLoginPolicy.parseTvLinkUri("https://kick.com/tv/login?uuid=uuid-123&code=654321")
        )
        assertEquals(
            TvLoginPolicy.TvLinkPayload(uuid = "uuid-456", code = "112233"),
            TvLoginPolicy.parseTvLinkUri("https://www.kick.com/tv/login/?code=112233&uuid=uuid-456")
        )
        assertEquals(
            TvLoginPolicy.TvLinkPayload(uuid = "uuid-789", code = "AB CD"),
            TvLoginPolicy.parseTvLinkUri("https://m.kick.com/tv/login?uuid=uuid-789&code=AB%20CD")
        )
        assertEquals(
            TvLoginPolicy.TvLinkPayload(uuid = "uuid-http", code = "135790"),
            TvLoginPolicy.parseTvLinkUri("http://kick.com/tv/login?uuid=uuid-http&code=135790")
        )
        assertEquals(
            TvLoginPolicy.TvLinkPayload(uuid = "uuid-http-m", code = "246802"),
            TvLoginPolicy.parseTvLinkUri("http://m.kick.com/tv/login/?code=246802&uuid=uuid-http-m")
        )
        assertEquals(
            TvLoginPolicy.TvLinkPayload(uuid = "uuid-custom", code = "998877"),
            TvLoginPolicy.parseTvLinkUri("kciktv://tv-login?uuid=uuid-custom&code=998877")
        )
        assertEquals(
            TvLoginPolicy.TvLinkPayload(uuid = "uuid-custom-slash", code = "334455"),
            TvLoginPolicy.parseTvLinkUri("kciktv://tv-login/?uuid=uuid-custom-slash&code=334455")
        )
        assertEquals(
            TvLoginPolicy.TvLinkPayload(uuid = "uuid-slash", code = "776655"),
            TvLoginPolicy.parseTvLinkUri("kciktv://tv/login?uuid=uuid-slash&code=776655")
        )
    }

    @Test
    fun parseTvLinkUri_rejectsUntrustedHostsWrongPathsAndMissingParams() {
        assertNull(TvLoginPolicy.parseTvLinkUri(null))
        assertNull(TvLoginPolicy.parseTvLinkUri(""))
        assertNull(TvLoginPolicy.parseTvLinkUri("   "))
        assertNull(TvLoginPolicy.parseTvLinkUri("ftp://kick.com/tv/login?uuid=u&code=c"))
        assertNull(TvLoginPolicy.parseTvLinkUri("https://evilkick.com/tv/login?uuid=u&code=c"))
        assertNull(TvLoginPolicy.parseTvLinkUri("https://player.kick.com/tv/login?uuid=u&code=c"))
        assertNull(TvLoginPolicy.parseTvLinkUri("https://kick.com:8443/tv/login?uuid=u&code=c"))
        assertNull(TvLoginPolicy.parseTvLinkUri("http://kick.com:8080/tv/login?uuid=u&code=c"))
        assertNull(TvLoginPolicy.parseTvLinkUri("https://evil@kick.com/tv/login?uuid=u&code=c"))
        assertNull(TvLoginPolicy.parseTvLinkUri("https://kick.com/xqc?uuid=u&code=c"))
        assertNull(TvLoginPolicy.parseTvLinkUri("kciktv://channel/xqc?uuid=u&code=c"))
        assertNull(TvLoginPolicy.parseTvLinkUri("https://kick.com/tv/login?uuid=u"))
        assertNull(TvLoginPolicy.parseTvLinkUri("https://kick.com/tv/login?code=c"))
        assertNull(TvLoginPolicy.parseTvLinkUri("https://kick.com/tv/login?uuid=&code=c"))
        assertNull(TvLoginPolicy.parseTvLinkUri("kciktv://tv-login?uuid=u&code=%20"))
        assertNull(TvLoginPolicy.parseTvLinkUri("https://evil.com\\@kick.com/tv/login?uuid=u&code=c"))
    }

    @Test
    fun isValidWebViewLoginOrigin_acceptsOnlyHttpsKickCom() {
        assertTrue(TvLoginPolicy.isValidWebViewLoginOrigin("https://kick.com"))
        assertTrue(TvLoginPolicy.isValidWebViewLoginOrigin("https://kick.com/"))
        assertTrue(TvLoginPolicy.isValidWebViewLoginOrigin("https://kick.com/mobile/login"))
        assertTrue(TvLoginPolicy.isValidWebViewLoginOrigin("HTTPS://KICK.COM:443/sanctum/csrf"))

        assertFalse(TvLoginPolicy.isValidWebViewLoginOrigin(null))
        assertFalse(TvLoginPolicy.isValidWebViewLoginOrigin(""))
        assertFalse(TvLoginPolicy.isValidWebViewLoginOrigin("about:blank"))
        assertFalse(TvLoginPolicy.isValidWebViewLoginOrigin("http://kick.com/"))
        assertFalse(TvLoginPolicy.isValidWebViewLoginOrigin("https://www.kick.com/"))
        assertFalse(TvLoginPolicy.isValidWebViewLoginOrigin("https://sub.kick.com/"))
        assertFalse(TvLoginPolicy.isValidWebViewLoginOrigin("https://evilkick.com/"))
        assertFalse(TvLoginPolicy.isValidWebViewLoginOrigin("https://kick.com:8443/"))
        assertFalse(TvLoginPolicy.isValidWebViewLoginOrigin("https://evil.com@kick.com/"))
        assertFalse(TvLoginPolicy.isValidWebViewLoginOrigin("https://evil.com\\@kick.com/"))
    }

    @Test
    fun extractLoginErrorMessage_parsesMessageErrorErrorsMapAndFallbacks() {
        assertEquals(
            "Invalid email or password",
            TvLoginPolicy.extractLoginErrorMessage(401, """{"message":"Invalid email or password"}""")
        )
        assertEquals(
            "Too many attempts",
            TvLoginPolicy.extractLoginErrorMessage(429, """{"error":"Too many attempts"}""")
        )
        assertEquals(
            "Nested error",
            TvLoginPolicy.extractLoginErrorMessage(400, """{"error":{"message":"Nested error"}}""")
        )
        assertEquals(
            "The email field is required.",
            TvLoginPolicy.extractLoginErrorMessage(
                422,
                """{"errors":{"email":["The email field is required."],"password":["Required"]}}"""
            )
        )
        assertEquals(
            "Invalid 2FA code",
            TvLoginPolicy.extractLoginErrorMessage(
                422,
                """{"message":null,"errors":{"one_time_password":["Invalid 2FA code"]}}"""
            )
        )
        assertEquals(
            "First array error",
            TvLoginPolicy.extractLoginErrorMessage(422, """{"errors":["First array error"]}""")
        )
        assertEquals(
            "Login failed (422)",
            TvLoginPolicy.extractLoginErrorMessage(422, """{"message":"   ","errors":{}}""")
        )
        assertEquals(
            "Login failed (500)",
            TvLoginPolicy.extractLoginErrorMessage(500, "not-json")
        )
        assertEquals(
            "Login failed (0)",
            TvLoginPolicy.extractLoginErrorMessage(0, null)
        )
    }

    @Test
    fun resolveSecChUaMobile_matchesMobileTokenInUserAgent() {
        assertEquals(
            "?1",
            TvLoginPolicy.resolveSecChUaMobile(
                "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36"
            )
        )
        assertEquals(
            "?1",
            TvLoginPolicy.resolveSecChUaMobile("Custom mobile agent")
        )
        assertEquals(
            "?0",
            TvLoginPolicy.resolveSecChUaMobile(
                "Mozilla/5.0 (Linux; Android 10; MiTV-MOOQ1) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
            )
        )
        assertEquals("?0", TvLoginPolicy.resolveSecChUaMobile(null))
        assertEquals("?0", TvLoginPolicy.resolveSecChUaMobile("   "))
    }

    @Test
    fun shouldUseDirectWebViewLoginPrimary_usesDirectOnlyOnPreApi26WithoutScopeAllProxy() {
        assertTrue(TvLoginPolicy.shouldUseDirectWebViewLoginPrimary(sdkInt = 23, isScopeAllProxy = false))
        assertTrue(TvLoginPolicy.shouldUseDirectWebViewLoginPrimary(sdkInt = 25, isScopeAllProxy = false))
        assertFalse(TvLoginPolicy.shouldUseDirectWebViewLoginPrimary(sdkInt = 23, isScopeAllProxy = true))
        assertFalse(TvLoginPolicy.shouldUseDirectWebViewLoginPrimary(sdkInt = 25, isScopeAllProxy = true))

        assertFalse(TvLoginPolicy.shouldUseDirectWebViewLoginPrimary(sdkInt = 26, isScopeAllProxy = false))
        assertFalse(TvLoginPolicy.shouldUseDirectWebViewLoginPrimary(sdkInt = 29, isScopeAllProxy = false))
        assertFalse(TvLoginPolicy.shouldUseDirectWebViewLoginPrimary(sdkInt = 35, isScopeAllProxy = false))
        assertFalse(TvLoginPolicy.shouldUseDirectWebViewLoginPrimary(sdkInt = 29, isScopeAllProxy = true))
    }

    @Test
    fun shouldFallbackToDirectWebViewLogin_triggersOn429OrMissingKpsdkUnlessBlocked() {
        assertTrue(
            TvLoginPolicy.shouldFallbackToDirectWebViewLogin(
                httpCode = 429,
                hasKpsdkTokenHeader = true,
                isScopeAllProxy = false,
                alreadyUsedDirectTransport = false
            )
        )
        assertTrue(
            TvLoginPolicy.shouldFallbackToDirectWebViewLogin(
                httpCode = null,
                hasKpsdkTokenHeader = false,
                isScopeAllProxy = false,
                alreadyUsedDirectTransport = false
            )
        )
        assertFalse(
            TvLoginPolicy.shouldFallbackToDirectWebViewLogin(
                httpCode = 429,
                hasKpsdkTokenHeader = true,
                isScopeAllProxy = false,
                alreadyUsedDirectTransport = true
            )
        )
        assertFalse(
            TvLoginPolicy.shouldFallbackToDirectWebViewLogin(
                httpCode = 429,
                hasKpsdkTokenHeader = false,
                isScopeAllProxy = true,
                alreadyUsedDirectTransport = false
            )
        )
        assertFalse(
            TvLoginPolicy.shouldFallbackToDirectWebViewLogin(
                httpCode = 401,
                hasKpsdkTokenHeader = true,
                isScopeAllProxy = false,
                alreadyUsedDirectTransport = false
            )
        )
        assertFalse(
            TvLoginPolicy.shouldFallbackToDirectWebViewLogin(
                httpCode = 422,
                hasKpsdkTokenHeader = true,
                isScopeAllProxy = false,
                alreadyUsedDirectTransport = false
            )
        )
        assertFalse(
            TvLoginPolicy.shouldFallbackToDirectWebViewLogin(
                httpCode = 500,
                hasKpsdkTokenHeader = true,
                isScopeAllProxy = false,
                alreadyUsedDirectTransport = false
            )
        )
    }

    @Test
    fun evaluateEmailLoginPreflight_enforcesOriginMainFrameAndKpsdkReadiness() {
        assertEquals(
            TvLoginPolicy.EmailLoginPreflightDecision.PAGE_NOT_READY,
            TvLoginPolicy.evaluateEmailLoginPreflight(
                currentUrl = "about:blank",
                isKpsdkReady = true,
                mainFrameLoadError = false
            )
        )
        assertEquals(
            TvLoginPolicy.EmailLoginPreflightDecision.PAGE_NOT_READY,
            TvLoginPolicy.evaluateEmailLoginPreflight(
                currentUrl = "https://kick.com/",
                isKpsdkReady = true,
                mainFrameLoadError = true
            )
        )
        assertEquals(
            TvLoginPolicy.EmailLoginPreflightDecision.KPSDK_NOT_READY,
            TvLoginPolicy.evaluateEmailLoginPreflight(
                currentUrl = "https://kick.com/",
                isKpsdkReady = false,
                mainFrameLoadError = false
            )
        )
        assertEquals(
            TvLoginPolicy.EmailLoginPreflightDecision.READY,
            TvLoginPolicy.evaluateEmailLoginPreflight(
                currentUrl = "https://kick.com/",
                isKpsdkReady = true,
                mainFrameLoadError = false
            )
        )
    }

    @Test
    fun findHeaderIgnoreCase_and_isIgnorableKpsdkHttpError_handleCaseAndFpEndpoints() {
        val headers = mapOf(
            "X-KPSDK-CT" to "token-upper",
            "x-kpsdk-cd" to "  payload-lower  ",
            "X-Empty" to "   "
        )
        assertEquals("token-upper", TvLoginPolicy.findHeaderIgnoreCase(headers, "x-kpsdk-ct"))
        assertEquals("token-upper", TvLoginPolicy.findHeaderIgnoreCase(headers, "X-Kpsdk-Ct"))
        assertEquals("payload-lower", TvLoginPolicy.findHeaderIgnoreCase(headers, "X-KPSDK-CD"))
        assertNull(TvLoginPolicy.findHeaderIgnoreCase(headers, "X-Empty"))
        assertNull(TvLoginPolicy.findHeaderIgnoreCase(headers, "X-Missing"))
        assertNull(TvLoginPolicy.findHeaderIgnoreCase(null, "x-kpsdk-ct"))

        assertTrue(
            TvLoginPolicy.isIgnorableKpsdkHttpError(
                statusCode = 429,
                url = "https://kick.com/149e9513-01fa-4fb0-aad4-566afd725d1b/2d206a39-8ed7-437e-a3be-862e0f06eea3/fp?x-kpsdk-v=j-0.0.0"
            )
        )
        assertTrue(
            TvLoginPolicy.isIgnorableKpsdkHttpError(
                statusCode = 429,
                url = "https://kick.com/assets/KPSDK/ips.js"
            )
        )
        assertFalse(
            TvLoginPolicy.isIgnorableKpsdkHttpError(
                statusCode = 429,
                url = "https://kick.com/mobile/login"
            )
        )
        assertFalse(
            TvLoginPolicy.isIgnorableKpsdkHttpError(
                statusCode = 500,
                url = "https://kick.com/fp?x-kpsdk-v=j-0.0.0"
            )
        )
        assertFalse(TvLoginPolicy.isIgnorableKpsdkHttpError(statusCode = 429, url = null))
    }

    @Test
    fun classifyEmailLoginHttpFailure_maps429NonPositiveAndServerErrors() {
        assertEquals(
            TvLoginPolicy.EmailLoginFailureKind.RATE_LIMITED_429,
            TvLoginPolicy.classifyEmailLoginHttpFailure(429)
        )
        assertEquals(
            TvLoginPolicy.EmailLoginFailureKind.PAGE_NOT_READY,
            TvLoginPolicy.classifyEmailLoginHttpFailure(0)
        )
        assertEquals(
            TvLoginPolicy.EmailLoginFailureKind.PAGE_NOT_READY,
            TvLoginPolicy.classifyEmailLoginHttpFailure(-1)
        )
        assertEquals(
            TvLoginPolicy.EmailLoginFailureKind.SERVER_OR_CREDENTIALS,
            TvLoginPolicy.classifyEmailLoginHttpFailure(401)
        )
        assertEquals(
            TvLoginPolicy.EmailLoginFailureKind.SERVER_OR_CREDENTIALS,
            TvLoginPolicy.classifyEmailLoginHttpFailure(422)
        )
        assertEquals(
            TvLoginPolicy.EmailLoginFailureKind.SERVER_OR_CREDENTIALS,
            TvLoginPolicy.classifyEmailLoginHttpFailure(500)
        )
    }
}
