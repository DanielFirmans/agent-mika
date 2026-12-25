package com.wangzan101.mika.opencode

import com.wangzan101.mika.settings.FeatureFlagsCapsuleTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpenCodeSettingsTest {
    private fun prefs() = FeatureFlagsCapsuleTest.MemoryPrefs()

    @Test fun portDefaultsAndClamps() {
        val s = OpenCodeSettings(prefs())
        assertEquals(OpenCodeSettings.DEFAULT_PORT, s.port)
        s.port = 12345
        assertEquals(12345, s.port)
        s.port = 100
        assertEquals(OpenCodeSettings.MIN_PORT, s.port)
        s.port = 99999
        assertEquals(OpenCodeSettings.MAX_PORT, s.port)
    }

    @Test fun portSurvivesReload() {
        val p = prefs()
        OpenCodeSettings(p).port = 5000
        assertEquals(5000, OpenCodeSettings(p).port)
    }

    @Test fun passwordGeneratedOnceThenStable() {
        val p = prefs()
        val a = OpenCodeSettings(p).password
        assertEquals(OpenCodeSettings.PASSWORD_LENGTH, a.length)
        assertEquals(a, OpenCodeSettings(p).password)
        assertNotEquals(a, OpenCodeSettings(prefs()).password)
    }

    @Test fun installedVersionRoundTrips() {
        val p = prefs()
        assertNull(OpenCodeSettings(p).installedVersion)
        OpenCodeSettings(p).installedVersion = "1.2.3"
        assertEquals("1.2.3", OpenCodeSettings(p).installedVersion)
        OpenCodeSettings(p).installedVersion = null
        assertNull(OpenCodeSettings(p).installedVersion)
    }

    @Test fun permissionModeParsesLegacyAndResolvesOverride() {
        assertEquals(OpenCodePermissionMode.RequestReview, OpenCodePermissionMode.parse("ask"))
        assertEquals(OpenCodePermissionMode.RequestReview, OpenCodePermissionMode.parse("request_review"))
        assertEquals(OpenCodePermissionMode.Default, OpenCodePermissionMode.parse("default"))
        assertEquals(OpenCodePermissionMode.Default, OpenCodePermissionMode.parse(null))
        assertEquals(OpenCodePermissionMode.Auto, OpenCodePermissionMode.parse("auto"))
        assertEquals(OpenCodePermissionMode.Turbo, OpenCodePermissionMode.parse("turbo"))
        assertEquals(OpenCodePermissionMode.Auto, OpenCodePermissionMode.resolve(null, OpenCodePermissionMode.Default))
        assertEquals(OpenCodePermissionMode.Turbo, OpenCodePermissionMode.resolve(null, OpenCodePermissionMode.Turbo))
        assertEquals(OpenCodePermissionMode.RequestReview, OpenCodePermissionMode.resolve("ask", OpenCodePermissionMode.Turbo))
        assertEquals(OpenCodePermissionMode.Turbo, OpenCodePermissionMode.resolve("default", OpenCodePermissionMode.Turbo))
    }
}