package com.moa.terminal.ssh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SshSupportTest {
    @Test
    fun tailscaleAddressesAreRecognizedWithoutMatchingPublicAddresses() {
        assertTrue(isTailscaleAddress("100.100.100.100"))
        assertTrue(isTailscaleAddress("100.64.0.1"))
        assertTrue(isTailscaleAddress("mac.tail1234.ts.net"))
        assertFalse(isTailscaleAddress("100.63.255.255"))
        assertFalse(isTailscaleAddress("100.128.0.1"))
        assertFalse(isTailscaleAddress("192.168.0.10"))
        assertFalse(isTailscaleAddress("100.not.an.ip"))
    }

    @Test
    fun tailscaleBrowserCheckBannerExposesTheApprovalUrl() {
        val banner = "# Tailscale SSH requires an additional check.\n" +
            "# To authenticate, visit: https://login.tailscale.com/a/example1234567890\n"
        assertEquals("https://login.tailscale.com/a/example1234567890", extractTailscaleCheckUrl(banner))
        assertNull(extractTailscaleCheckUrl("Welcome to ordinary OpenSSH"))
    }

    @Test
    fun tailscaleCheckErrorIsNotReportedAsANetworkTimeout() {
        val text = friendlySshError(TailscaleAuthCheckException("https://login.tailscale.com/a/example"))
        assertTrue(text.contains("Tailscale SSH 추가 인증"))
        assertTrue(text.contains("https://login.tailscale.com/a/example"))
        assertFalse(text.contains("응답 시간이 초과"))
    }
}
