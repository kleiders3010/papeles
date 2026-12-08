package com.jurisgames.papeles.desktop

import com.jurisgames.papeles.ui.Feedback
import kotlin.test.Test
import kotlin.test.assertFalse

/**
 * Guard (Toma safety audit TM-5, 2026-11-24; APP-RULES 85): feedback names the system by its release, never
 * os.version (on Android the kernel build string, which narrows down the phone).
 */
class FeedbackSystemTest {
    @Test fun feedbackNeverSendsTheOsVersion() {
        val v = System.getProperty("os.version")
        val sent = Feedback.json("bug", "words", "", "1", "diagnostics line")
        assertFalse(v.isNotBlank() && sent.contains(v), "the report carries os.version ($v): $sent")
    }

    /** APP-RULES 148: an open feedback dialog and what is written in it come back after Android recreates the app. */
    @Test fun feedbackBeingWrittenSurvivesARestart() {
        val ui = java.io.File("../shared/src/com/jurisgames/papeles/ui")
        val dialog = ui.resolve("FeedbackDialog.kt").readText()
        for (v in listOf("kind", "message", "email", "include"))
            kotlin.test.assertTrue(Regex("""var $v by (androidx\.compose\.runtime\.saveable\.)?rememberSaveable""").containsMatchIn(dialog), "feedback $v is lost on a restart")
        kotlin.test.assertTrue(Regex("""var feedback by (androidx\.compose\.runtime\.saveable\.)?rememberSaveable""").containsMatchIn(ui.resolve("PapelesApp.kt").readText()),
            "the feedback dialog doesn't reopen after a restart")
    }
}
