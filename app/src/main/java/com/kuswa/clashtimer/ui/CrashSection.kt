package com.kuswa.clashtimer.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.kuswa.clashtimer.crash.CrashActivity
import com.kuswa.clashtimer.crash.CrashReport
import com.kuswa.clashtimer.crash.CrashReporter
import com.kuswa.clashtimer.ui.theme.Wood

/** The "Last crash" card: the last saved crash report (crash/CrashReporter.kt), with Copy / Show / Clear. */
@Composable
fun CrashCard() {
    val context = LocalContext.current
    var report by remember { mutableStateOf(CrashReporter.lastReport(context)) }
    var expanded by remember { mutableStateOf(false) }

    WoodCard(title = "Last crash") {
        val r = report
        if (r == null) {
            Note("None saved.", color = Wood.Ok)
        } else {
            CardText("${CrashReport.time(r) ?: "?"}\n${CrashReport.summary(r)}", color = Wood.Error)
            ButtonRow {
                SlotButton("Copy", tone = Tone.GOLD, onClick = {
                    context.getSystemService(ClipboardManager::class.java)
                        ?.setPrimaryClip(ClipData.newPlainText("Clash Timers crash", r))
                })
                SlotButton(if (expanded) "Hide" else "Show", onClick = { expanded = !expanded })
                SlotButton("Clear", onClick = {
                    CrashReporter.clear(context)
                    report = null
                    expanded = false
                })
            }
            if (expanded) MonoBox(r)
        }
        ButtonRow {
            if (r != null) SlotButton("Open crash screen", onClick = { context.startActivity(CrashActivity.intent(context)) })
            // Lets the player check that the crash screen opens on their phone (no adb to check it otherwise).
            SlotButton("Test crash screen", tone = Tone.RED, onClick = {
                throw RuntimeException("Test crash from the Diagnostics button (not a real error)")
            })
        }
    }
}
