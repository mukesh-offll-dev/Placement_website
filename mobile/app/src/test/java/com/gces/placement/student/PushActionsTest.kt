package com.gces.placement.student

import com.gces.placement.student.push.Push
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PushActionsTest {

    @Test
    fun driveNotificationsGetViewDriveOnlyWithAJob() {
        assertEquals("View drive", Push.shortcutLabel(mapOf("type" to "JOB", "jobId" to "12")))
        assertEquals("View drive", Push.shortcutLabel(mapOf("type" to "DEADLINE", "actionUrl" to "/student/jobs/12")))
        assertNull(Push.shortcutLabel(mapOf("type" to "PLACEMENT_DRIVE")))
    }

    @Test
    fun applicationAndVerificationShortcuts() {
        assertEquals("Track application", Push.shortcutLabel(mapOf("type" to "APPLICATION")))
        assertEquals("Track application", Push.shortcutLabel(mapOf("type" to "INTERVIEW")))
        assertEquals("Open verification", Push.shortcutLabel(mapOf("type" to "VERIFICATION")))
    }

    @Test
    fun generalAnnouncementsHaveNoShortcut() {
        assertNull(Push.shortcutLabel(mapOf("type" to "GENERAL")))
        assertNull(Push.shortcutLabel(emptyMap()))
    }
}
