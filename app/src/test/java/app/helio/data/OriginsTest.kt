package app.helio.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The provenance rule, without Health Connect in the way: one source per value, the strap first, and
 * a marker only when the value is not the strap's.
 */
class OriginsTest {
    private val zepp = "com.huami.watch.hmwatchmanager"
    private val zeppNew = "com.huami.midong"
    private val phone = "com.google.android.apps.fitness"
    private val other = "app.helio.aeon.test"

    @Test fun strapIsRecognisedUnderEitherPackage() {
        assertTrue(Origins.isStrap(zepp))
        assertTrue(Origins.isStrap(zeppNew))
        assertTrue(Origins.isStrap("com.zepp.health"))
        assertFalse(Origins.isStrap(phone))
        assertFalse(Origins.isStrap(null))
    }

    @Test fun strapWinsEvenWithFewerRecords() {
        // One strap record beats nine hundred phone records: the value is the strap's or it is not.
        assertEquals(zepp, Origins.pick(mapOf(phone to 900, zepp to 1)))
    }

    @Test fun phoneFillsOnlyWhenTheStrapHasNothing() {
        assertEquals(phone, Origins.pick(mapOf(phone to 12)))
        assertNull(Origins.pick(emptyMap()))
    }

    @Test fun twoPhoneAppsNeverBlend() {
        // No strap: exactly one app is chosen, the one with the most records, and the package name
        // breaks a tie so the same day picks the same app on every sync.
        assertEquals(phone, Origins.pick(mapOf(other to 3, phone to 40)))
        assertEquals(other, Origins.pick(mapOf(phone to 5, other to 5)))
    }

    @Test fun strapValuesCarryNoMarker() {
        assertNull(Origins.marker(zepp))
        assertNull(Origins.marker(zeppNew))
    }

    @Test fun absentValuesCarryNoMarker() {
        assertNull(Origins.marker(null))
        assertNull(Origins.marker(""))
    }

    @Test fun otherOriginsAreNamed() {
        assertEquals("from phone", Origins.marker(phone))
        // A package the app cannot place is described, not printed: a package name is a developer
        // identifier and has no business on a screen a stranger reads. It still never reads as the
        // strap's, which is the claim that matters.
        assertEquals("from another app", Origins.marker(other))
    }

    @Test fun markedMeansKnownAndNotStrap() {
        assertTrue(Origins.isMarked(phone))
        assertTrue(Origins.isMarked(other))
        assertFalse(Origins.isMarked(zepp))
        assertFalse(Origins.isMarked(null))
    }
}
