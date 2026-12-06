package app.helio

import app.helio.domain.Profile
import app.helio.domain.ProfileInput
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull

class ProfileInputTest {
    @Test fun validPasses() = assertNull(ProfileInput.validate("2002", "", 480, 2026))
    @Test fun badYear() = assertNotNull(ProfileInput.validate("abcd", "", 480, 2026))
    @Test fun tooYoung() = assertNotNull(ProfileInput.validate("2015", "", 480, 2026))
    @Test fun maxHrRange() { assertNotNull(ProfileInput.validate("2002", "300", 480, 2026)); assertNull(ProfileInput.validate("2002", "190", 480, 2026)) }
    @Test fun sleepRange() = assertNotNull(ProfileInput.validate("2002", "", 700, 2026))
    @Test fun maxHrUsesOverride() { assertEquals(190.0, Profile(maxHr = 190).maxHrOrEstimate(), 1e-9); assertEquals(208.0 - 0.7 * 24, Profile().maxHrOrEstimate(), 1e-9) }
}
