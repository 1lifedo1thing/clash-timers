package com.kuswa.clashtimer.ui

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.kuswa.clashtimer.ui.theme.Wood

/** Supercell's required wording for fan content (supercell.com/fan-content-policy). */
const val FAN_CONTENT_DISCLAIMER =
    "This material is unofficial and is not endorsed by Supercell. For more information see " +
        "Supercell's Fan Content Policy: www.supercell.com/fan-content-policy."

/** About: version, offline note, Supercell's fan content disclaimer, credits and the font licence. */
@Composable
fun AboutCard() {
    val context = LocalContext.current
    val version = remember { appVersion(context) }
    var showLicence by remember { mutableStateOf(false) }

    WoodCard(title = "About", trailing = { Note("Clash Timers $version") }) {
        CardText("Timers work fully offline", color = Wood.Ok)
        CardText(
            "The timers use only the village data you copy in Clash of Clans, kept on this phone. The internet " +
                "is used only if you add your own API key (Online tab), and then only to fetch war and ranked " +
                "data through the RoyaleAPI proxy (plus your league icon from Supercell). No account, no ads, no tracking.",
        )
        Note(FAN_CONTENT_DISCLAIMER)
        Note(
            "Clash of Clans names and images are the property of Supercell. Names, upgrade times and images " +
                "come from the clash-of-clans-data package. Font: Lilita One by Juan Montoreano, " +
                "SIL Open Font License 1.1.",
        )
        SlotButton(if (showLicence) "Hide font licence" else "Show font licence", onClick = { showLicence = !showLicence })
        if (showLicence) {
            val licence = remember { readAsset(context, "licenses/LilitaOne-OFL.txt") }
            Note(licence)
        }
    }
}

/** `1.0 (1)` from the installed package. */
private fun appVersion(context: Context): String = runCatching {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
    "${info.versionName} ($code)"
}.getOrDefault("")

private fun readAsset(context: Context, path: String): String =
    runCatching { context.assets.open(path).bufferedReader().use { it.readText() } }.getOrDefault("Licence file missing.")
