package app.helio.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Heart Rate Measurement characteristic as the standard defines it: a flags byte, an 8- or
 * 16-bit value, then optional energy and RR fields that have to be skipped correctly or every byte
 * after them is misread.
 */
class HrParserTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test fun eightBitValue() {
        val f = HrParser.parse(bytes(0x00, 72))!!
        assertEquals(72, f.bpm)
        assertEquals(Contact.NotSupported, f.contact)
        assertNull(f.energyKcal)
        assertTrue(f.rrMs.isEmpty())
        assertEquals(false, f.sixteenBit)
    }

    @Test fun sixteenBitValue() {
        // 0x012C = 300 bpm, which only a 16-bit field can carry.
        val f = HrParser.parse(bytes(0x01, 0x2C, 0x01))!!
        assertEquals(300, f.bpm)
        assertTrue(f.sixteenBit)
    }

    @Test fun contactBitsAreThreeStates() {
        assertEquals(Contact.NotSupported, HrParser.parse(bytes(0x00, 60))!!.contact)
        assertEquals(Contact.NotSupported, HrParser.parse(bytes(0x02, 60))!!.contact)
        assertEquals(Contact.NoContact, HrParser.parse(bytes(0x04, 60))!!.contact)
        assertEquals(Contact.Contact, HrParser.parse(bytes(0x06, 60))!!.contact)
    }

    @Test fun energyFieldIsParsedAndSkipped() {
        // flags 0x08: energy present, 8-bit value, then a uint16 energy of 0x0102.
        val f = HrParser.parse(bytes(0x08, 80, 0x02, 0x01))!!
        assertEquals(80, f.bpm)
        assertEquals(258, f.energyKcal)
    }

    @Test fun rrIntervalsFollowEnergyCorrectly() {
        // flags 0x18: energy and RR present. Value 90, energy 300, then two RR intervals.
        val f = HrParser.parse(bytes(0x18, 90, 0x2C, 0x01, 0x00, 0x04, 0x00, 0x03))!!
        assertEquals(90, f.bpm)
        assertEquals(300, f.energyKcal)
        assertEquals(listOf(1024, 768), f.rrMs)
    }

    @Test fun truncatedFramesAreRejectedRatherThanGuessed() {
        assertNull(HrParser.parse(bytes()))
        assertNull(HrParser.parse(bytes(0x00)))
        assertNull(HrParser.parse(bytes(0x01, 0x2C)))            // 16-bit flag, one byte of value
        assertNull(HrParser.parse(bytes(0x08, 80, 0x02)))        // energy flag, one byte of energy
    }

    @Test fun zeroHeartRateIsNotAReading() {
        assertNull(HrParser.parse(bytes(0x00, 0)))
        assertNull(HrParser.parse(bytes(0x01, 0x00, 0x00)))
    }

    @Test fun batteryIsAPercentageOrNothing() {
        assertEquals(82, HrParser.batteryLevel(bytes(82)))
        assertEquals(0, HrParser.batteryLevel(bytes(0)))
        assertEquals(100, HrParser.batteryLevel(bytes(100)))
        // Outside 0 to 100 is not a percentage, and must not be clamped into a plausible number.
        assertNull(HrParser.batteryLevel(bytes(200)))
        assertNull(HrParser.batteryLevel(bytes()))
    }
}
