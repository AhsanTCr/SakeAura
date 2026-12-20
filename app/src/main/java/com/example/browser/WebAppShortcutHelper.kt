package com.example.browser

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import java.util.Locale

object WebAppShortcutHelper {
    const val EXTRA_APP_MODE = "com.ahsantcr.sakeaura.EXTRA_APP_MODE"
    const val EXTRA_TARGET_URL = "com.ahsantcr.sakeaura.EXTRA_TARGET_URL"

    fun isLowRamDevice(context: Context): Boolean {
        return runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            am?.isLowRamDevice == true || (am?.memoryClass ?: 256) <= 192
        }.getOrDefault(false)
    }

    fun pinSiteShortcut(
        context: Context,
        title: String,
        url: String
    ): Result<String> = runCatching {
        val cleanUrl = url.trim()
        require(cleanUrl.startsWith("http://", true) || cleanUrl.startsWith("https://", true)) {
            "Only web URLs can be pinned to the home screen."
        }
        val host = runCatching { Uri.parse(cleanUrl).host?.removePrefix("www.") }.getOrNull().orEmpty()
        val displayTitle = title.trim().ifBlank { host.ifBlank { "Web App" } }.take(28)

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse(cleanUrl)
            putExtra(EXTRA_APP_MODE, true)
            putExtra(EXTRA_TARGET_URL, cleanUrl)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

        val iconBitmap = generateShortcutIcon(displayTitle)
        val shortcutId = "sakeaura_app_${cleanUrl.lowercase(Locale.US).hashCode()}"
        val shortcut = ShortcutInfoCompat.Builder(context, shortcutId)
            .setShortLabel(displayTitle)
            .setLongLabel(displayTitle)
            .setIcon(IconCompat.createWithBitmap(iconBitmap))
            .setIntent(launchIntent)
            .build()

        val supported = ShortcutManagerCompat.isRequestPinShortcutSupported(context)
        if (!supported) {
            error("Your launcher does not support pinned shortcuts.")
        }
        val requested = ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
        if (!requested) {
            error("Unable to add shortcut to your home screen.")
        }
        "Pinned \"$displayTitle\" as a home-screen web app"
    }

    private fun generateShortcutIcon(label: String): Bitmap {
        val size = 192
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val palette = intArrayOf(
            Color.rgb(2, 132, 199),   // Aura Sky
            Color.rgb(5, 150, 105),   // Aura Emerald
            Color.rgb(99, 102, 241),  // Aura Indigo
            Color.rgb(15, 23, 42)     // Deep Slate
        )
        val colorIndex = (label.hashCode() and 0x7fffffff) % palette.size

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette[colorIndex]
        }
        canvas.drawRoundRect(RectF(8f, 8f, size - 8f, size - 8f), 42f, 42f, bgPaint)

        val initial = label.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "S"
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            textSize = 92f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val baseline = size / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(initial, size / 2f, baseline, textPaint)
        return bitmap
    }
}
