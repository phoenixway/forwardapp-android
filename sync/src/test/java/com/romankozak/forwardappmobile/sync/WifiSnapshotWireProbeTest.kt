package com.romankozak.forwardappmobile.sync

import org.junit.Assert.assertThrows
import org.junit.Test

class WifiSnapshotWireProbeTest {
    @Test fun detectsMissingAssignmentInALaterDocument() {
        val json = """{"snapshotBundle":{"dayThemeAssignmentDocuments":[{"dayPlanId":"first","assignments":[]},{"dayPlanId":"second"}]}}"""
        assertThrows(IllegalArgumentException::class.java) { verifyWifiSnapshotWire(json.reader()) }
    }

    @Test fun detectsMinifiedFieldsInFirstObject() {
        val json = """{"snapshotBundle":{"dayTasks":[null,{"a":"task","b":"plan"}]}}"""
        assertThrows(IllegalArgumentException::class.java) { verifyWifiSnapshotWire(json.reader()) }
    }

    @Test fun acceptsAnOrdinaryVerifiedEnvelope() {
        val json = """{"settings":{"settings":{}},"snapshotBundle":{"snapshotVersion":2,"dayThemeAssignmentDocuments":[{"dayPlanId":"day","assignments":[{"entityId":"task","dayThemeIds":["theme"]}]}]}}"""
        verifyWifiSnapshotWire(json.reader())
    }
}
