package app.helio.ble

import android.Manifest.permission
import org.junit.Assert.*
import org.junit.Test

class BleAccessTest {
    @Test fun olderPhonesOnlyNeedLocationWhenSearching() {
        assertEquals(listOf(permission.ACCESS_COARSE_LOCATION), BleAccess.required(scan = true, sdk = 28))
        for (sdk in 29..30) {
            assertEquals(listOf(permission.ACCESS_FINE_LOCATION), BleAccess.required(scan = true, sdk = sdk))
        }
        for (sdk in 28..30) assertTrue(BleAccess.required(scan = false, sdk = sdk).isEmpty())
    }

    @Test fun nearbyDevicesReplacesLocationForAndroid12AndLater() {
        for (sdk in listOf(31, 32, 33, 34, 35, 36)) {
            assertEquals(listOf(permission.BLUETOOTH_SCAN, permission.BLUETOOTH_CONNECT),
                BleAccess.required(scan = true, sdk = sdk))
            assertEquals(listOf(permission.BLUETOOTH_CONNECT), BleAccess.required(scan = false, sdk = sdk))
        }
    }

    @Test fun canceledAndPartialResultsNeverStartAScan() {
        val connectOnly = mapOf(permission.BLUETOOTH_CONNECT to true)
        assertFalse(BleAccess.accepted(true, 35, emptyMap()))
        assertFalse(BleAccess.accepted(false, 35, emptyMap()))
        assertFalse(BleAccess.accepted(true, 35, connectOnly))
        assertFalse(BleAccess.accepted(true, 35, connectOnly + (permission.BLUETOOTH_SCAN to false)))
        assertTrue(BleAccess.accepted(true, 35, connectOnly + (permission.BLUETOOTH_SCAN to true)))
        assertTrue(BleAccess.accepted(false, 35, connectOnly))
    }

    @Test fun coarseGrantAloneCannotStartAndroid11Scan() {
        val coarse = mapOf(permission.ACCESS_COARSE_LOCATION to true)
        assertTrue(BleAccess.accepted(true, 28, coarse))
        assertFalse(BleAccess.accepted(true, 30, coarse))
        assertTrue(BleAccess.accepted(true, 30, mapOf(permission.ACCESS_FINE_LOCATION to true)))
    }
}
