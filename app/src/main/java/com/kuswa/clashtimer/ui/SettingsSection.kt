package com.kuswa.clashtimer.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.kuswa.clashtimer.core.AppSettings
import com.kuswa.clashtimer.core.BoostSettings
import com.kuswa.clashtimer.core.GameIds
import com.kuswa.clashtimer.core.VillageExport
import com.kuswa.clashtimer.notify.Notifier
import com.kuswa.clashtimer.ui.theme.Wood

private const val H = 3600L

/**
 * Settings: notifications, boost amounts, helpers and builders, in wood cards. Every change is saved at
 * once and the widget is redrawn by [onChange]'s caller. Widget look and times are on the Widgets tab.
 */
@Composable
fun SettingsTab(
    settings: AppSettings,
    export: VillageExport?,
    /** The screen's 1-second clock, so the notification permission state is re-read after a trip to settings. */
    now: Long,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
) {
    val context = LocalContext.current
    val b = settings.boosts
    fun boosts(f: (BoostSettings) -> BoostSettings) = onChange { it.copy(boosts = f(it.boosts)) }

    // Re-read notification permission after the system dialog or a trip to the settings app.
    var permissionTick by remember { mutableIntStateOf(0) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permissionTick++ }
    val notificationsAllowed = remember(now, permissionTick) { Notifier.allowed(context) }
    var confirmReset by remember { mutableStateOf(false) }

    WoodCard(title = "Notifications") {
        SwitchLine("Builder, lab or pet house free", settings.notificationsEnabled, hint = "Also when a helper is ready", divider = false) { on ->
            onChange { it.copy(notificationsEnabled = on) }
            if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !Notifier.allowed(context)) {
                askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (settings.notificationsEnabled && !notificationsAllowed) {
            Note("Notifications are blocked for this app, so nothing will be shown.", color = Wood.Error)
            ButtonRow {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    SlotButton("Allow", tone = Tone.GOLD, onClick = { askPermission.launch(Manifest.permission.POST_NOTIFICATIONS) })
                }
                SlotButton("Open settings", onClick = { openNotificationSettings(context); permissionTick++ })
            }
        }
        Groove()
        Note(
            "If notifications arrive late or not after a reboot, allow Auto-start and set battery use to " +
                "\"No restrictions\" for Clash Timers.",
        )
        SlotButton("App settings (battery, auto-start)", onClick = { openAppSettings(context) })
    }

    WoodCard(title = "Potions & snacks", trailing = { Note("hours saved per hour") }) {
        HoursLine("Builder potion", "builder_potion", "All builders, Goblin too", b.builderPotionSavingSec, 1..47, divider = false) { v -> boosts { it.copy(builderPotionSavingSec = v) } }
        HoursLine("Builder Bite", "builder_bite", "All builders", b.builderBiteSavingSec, 1..23) { v -> boosts { it.copy(builderBiteSavingSec = v) } }
        HoursLine("Research potion", "research_potion", "Lab and Goblin Researcher", b.researchPotionSavingSec, 1..47) { v -> boosts { it.copy(researchPotionSavingSec = v) } }
        HoursLine("Pet potion", "pet_potion", "Pet house", b.petPotionSavingSec, 1..47) { v -> boosts { it.copy(petPotionSavingSec = v) } }
        HoursLine("Study Soup", "study_soup", "Lab, Goblin Researcher and pets", b.studySoupSavingSec, 1..23) { v -> boosts { it.copy(studySoupSavingSec = v) } }
        Note("Potions and snacks stack with each other and with the helpers.")
    }

    WoodCard(title = "Helpers & builders") {
        AutoHoursLine(
            "Builder's Apprentice",
            "apprentice",
            b.apprenticeSavingSecOverride,
            auto = export?.helper(GameIds.HELPER_BUILDERS_APPRENTICE)?.level?.times(H),
            range = 1..24,
            divider = false,
        ) { v -> boosts { it.copy(apprenticeSavingSecOverride = v) } }
        AutoHoursLine(
            "Lab Assistant",
            "lab_assistant",
            b.labAssistantSavingSecOverride,
            auto = export?.helper(GameIds.HELPER_LAB_ASSISTANT)?.level?.times(H),
            range = 1..24,
        ) { v -> boosts { it.copy(labAssistantSavingSecOverride = v) } }
        SettingLine("New helper session every", hint = "23 h, as measured in game") {
            WoodStepper(
                "${b.helperPeriodSec / H} h",
                onMinus = (b.helperPeriodSec - H).takeIf { it >= 2 * H }?.let { v -> { boosts { it.copy(helperPeriodSec = v) } } },
                onPlus = (b.helperPeriodSec + H).takeIf { it <= 48 * H }?.let { v -> { boosts { it.copy(helperPeriodSec = v) } } },
            )
        }
        val derived = export?.derivedTotalBuilders
        val total = settings.totalBuildersOverride
        val shown = total ?: derived ?: AppSettings.DEFAULT_TOTAL_BUILDERS
        SettingLine(
            "Total builders",
            hint = if (total == null) "Auto: Builder's Huts + B.O.B's Hut in the export" else "Set by hand",
        ) {
            if (total != null) AutoChip { onChange { it.copy(totalBuildersOverride = null) } }
            WoodStepper(
                if (total == null) "Auto $shown" else "$shown",
                onMinus = (shown - 1).takeIf { it >= 1 }?.let { v -> { onChange { it.copy(totalBuildersOverride = v) } } },
                onPlus = (shown + 1).takeIf { it <= 10 }?.let { v -> { onChange { it.copy(totalBuildersOverride = v) } } },
            )
        }
    }

    SlotButton("Reset settings to defaults", tone = Tone.RED, onClick = { confirmReset = true })

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset settings?", style = lilita(20f, Wood.Gold)) },
            text = { CardText("Potion, helper, builder, notification and widget look settings go back to their defaults. Villages and the API key stay.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    onChange { AppSettings(liveCountdown = it.liveCountdown, playerName = it.playerName) }
                }) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
        )
    }
}

/** A potion's saving per hour of use: icon, name, `9 h` stepper. */
@Composable
private fun HoursLine(label: String, icon: String, hint: String, seconds: Long, range: IntRange, divider: Boolean = true, onSet: (Long) -> Unit) {
    val h = (seconds / H).toInt()
    SettingLine(label, hint = "$hint · ${h + 1}x", divider = divider, icon = icon) {
        WoodStepper(
            "$h h",
            onMinus = (h - 1).takeIf { it in range }?.let { v -> { onSet(v * H) } },
            onPlus = (h + 1).takeIf { it in range }?.let { v -> { onSet(v * H) } },
        )
    }
}

/** Helper saving per session; null = automatic (helper level in hours from the export). */
@Composable
private fun AutoHoursLine(
    label: String,
    icon: String,
    override: Long?,
    auto: Long?,
    range: IntRange,
    divider: Boolean = true,
    onSet: (Long?) -> Unit,
) {
    val current = ((override ?: auto ?: 0L) / H).toInt()
    SettingLine(
        label,
        hint = if (override == null) "Saves its level in hours per session" else "Set by hand (hours per session)",
        divider = divider,
        icon = icon,
    ) {
        if (override != null) AutoChip { onSet(null) }
        WoodStepper(
            if (override == null) "Auto ${auto?.let { "${it / H} h" } ?: ""}".trim() else "$current h",
            onMinus = (current - 1).takeIf { it in range }?.let { v -> { onSet(v * H) } },
            onPlus = (current + 1).takeIf { it in range }?.let { v -> { onSet(v * H) } },
        )
    }
}

/** Back to automatic. */
@Composable
private fun AutoChip(onClick: () -> Unit) {
    SlotButton("Auto", tone = Tone.GOLD, onClick = onClick)
}

private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }.onFailure { openAppSettings(context) }
}

fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}
