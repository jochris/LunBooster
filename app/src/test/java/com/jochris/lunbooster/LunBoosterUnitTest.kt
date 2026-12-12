package com.jochris.lunbooster

import com.jochris.lunbooster.data.local.GameProfileEntity
import com.jochris.lunbooster.data.model.UserPreferences
import com.jochris.lunbooster.system.AdbProtocolClient
import com.jochris.lunbooster.system.AppUpdateManager
import com.jochris.lunbooster.system.InternalAdbEngine
import java.security.KeyPairGenerator
import java.security.SecureRandom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LunBoosterUnitTest {

    @Test
    fun defaultAdbConnectPortIsAutoNotHardcoded5555() {
        val prefs = UserPreferences()
        assertEquals(0, prefs.adbLastConnectPort)
        assertEquals(3, prefs.recorderCountdownSeconds)
    }

    @Test
    fun selfSignedX509CertificateVerifiesCorrectly() {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048, SecureRandom())
        val pair = kpg.generateKeyPair()

        val cert = AdbProtocolClient.generateSelfSignedX509Cert(pair)
        cert.checkValidity()
        cert.verify(pair.public)
        assertEquals("CN=LunBooster", cert.subjectX500Principal.name)
        assertEquals(pair.public, cert.publicKey)
    }

    @Test
    fun parsePairingInputHandlesAllFormats() {
        val codeOnly = InternalAdbEngine.parsePairingInput("123456")
        assertEquals("123456", codeOnly.pairingCode)
        assertEquals(0, codeOnly.pairingPort)
        assertNull(codeOnly.explicitHost)

        val codeThenPort = InternalAdbEngine.parsePairingInput("123456 37891")
        assertEquals("123456", codeThenPort.pairingCode)
        assertEquals(37891, codeThenPort.pairingPort)

        val portThenCode = InternalAdbEngine.parsePairingInput("41235 654321")
        assertEquals("654321", portThenCode.pairingCode)
        assertEquals(41235, portThenCode.pairingPort)

        val ipPortAndCode = InternalAdbEngine.parsePairingInput("192.168.1.25:38901 112233")
        assertEquals("112233", ipPortAndCode.pairingCode)
        assertEquals(38901, ipPortAndCode.pairingPort)
        assertEquals("192.168.1.25", ipPortAndCode.explicitHost)
    }

    @Test
    fun updateManagerRejectsUnsafeAndNonHttpsUrls() {
        assertTrue(AppUpdateManager.isSafeHttpsUrl("https://github.com/jochris/LunBooster/releases/latest"))
        assertTrue(AppUpdateManager.isSafeHttpsUrl("https://app.jochris.lol/downloads/LunBooster-2.1.0.apk"))
        assertFalse(AppUpdateManager.isSafeHttpsUrl("http://insecure.example.com/app.apk"))
        assertFalse(AppUpdateManager.isSafeHttpsUrl("javascript:alert(1)"))
        assertFalse(AppUpdateManager.isSafeHttpsUrl("file:///sdcard/evil.apk"))
        assertFalse(AppUpdateManager.isSafeHttpsUrl("https://example.com/with space.apk"))
        assertFalse(AppUpdateManager.isSafeHttpsUrl(""))
        assertFalse(AppUpdateManager.isSafeHttpsUrl(null))
    }

    @Test
    fun gameProfilePerGameOverridesHaveSafeDefaults() {
        val profile = GameProfileEntity(
            packageName = "com.mobile.legends",
            displayName = "Mobile Legends"
        )
        assertTrue(profile.lockPeakRefreshRate)
        assertEquals(0, profile.targetRefreshRateHz)
        assertTrue(profile.enableAdbBoost)
        assertTrue(profile.adbForceStopBackground)
        assertFalse(profile.adbCompileSpeedProfile)
    }
}
