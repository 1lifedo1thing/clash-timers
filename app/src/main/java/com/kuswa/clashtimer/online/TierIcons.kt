package com.kuswa.clashtimer.online

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File

/**
 * League tier icons for the Ranked widget. The API gives an image URL on Supercell's asset server
 * (`api-assets.clashofclans.com`); each tier's icon is fetched once, only with an API key, and kept in
 * `files/tier_icons/<id>.png`.
 */
object TierIcons {
    private const val DIR = "tier_icons"
    private const val HOST = "api-assets.clashofclans.com"

    fun file(context: Context, tierId: Int): File = File(File(context.filesDir, DIR), "$tierId.png")

    fun bitmap(context: Context, tierId: Int): Bitmap? =
        file(context, tierId).takeIf { it.isFile }?.let { runCatching { BitmapFactory.decodeFile(it.path) }.getOrNull() }

    /** Downloads the icon if it isn't saved yet. Only https URLs on Supercell's asset server. Never throws. */
    suspend fun ensure(context: Context, tierId: Int, url: String?): Boolean = withContext(Dispatchers.IO) {
        val target = file(context, tierId)
        if (target.isFile) return@withContext true
        if (tierId <= 0 || url == null || !url.startsWith("https://$HOST/")) return@withContext false
        runCatching {
            CocClient.defaultHttp.newCall(Request.Builder().url(url).build()).execute().use { r ->
                val bytes = r.body?.bytes()
                if (!r.isSuccessful || bytes == null || bytes.size > 512 * 1024) return@use false
                // Only keep it if it really is an image.
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@use false
                target.parentFile?.mkdirs()
                val tmp = File(target.path + ".tmp")
                tmp.writeBytes(bytes)
                tmp.renameTo(target)
            }
        }.getOrDefault(false)
    }
}
