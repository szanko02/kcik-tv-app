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
}
