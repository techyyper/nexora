package com.kyy.launcher

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Главный цвет значка: самый частый среди «цветных» пикселей.
 * null — значок серый, чёрный или белый, тогда окно запуска остаётся в цветах темы.
 */
internal fun dominantIconColor(source: Bitmap): Color? = runCatching {
    val soft = if (Build.VERSION.SDK_INT >= 26 && source.config == Bitmap.Config.HARDWARE)
        source.copy(Bitmap.Config.ARGB_8888, false) else source
    val n = 48
    val small = Bitmap.createScaledBitmap(soft, n, n, true)
    val px = IntArray(n * n)
    small.getPixels(px, 0, n, 0, 0, n, n)
    val count = IntArray(4096)
    val red = IntArray(4096)
    val green = IntArray(4096)
    val blue = IntArray(4096)
    var opaque = 0
    var colorful = 0
    for (p in px) {
        if (p ushr 24 < 200) continue
        opaque++
        val r = p shr 16 and 255
        val g = p shr 8 and 255
        val b = p and 255
        val hi = maxOf(r, g, b)
        // насыщенность не ниже 0,25 и не почти чёрный
        if (hi < 46 || (hi - minOf(r, g, b)) * 4 < hi) continue
        colorful++
        val key = (r shr 4 shl 8) or (g shr 4 shl 4) or (b shr 4)
        count[key]++; red[key] += r; green[key] += g; blue[key] += b
    }
    // пара цветных точек на чёрно-белом значке цвет окна не задаёт
    if (colorful == 0 || colorful < opaque * 0.08f) return@runCatching null
    var top = 0
    for (i in count.indices) if (count[i] > count[top]) top = i
    val c = count[top]
    Color(red[top] / c, green[top] / c, blue[top] / c)
}.getOrNull()

/** Цвет окна запуска под тот значок, что сейчас виден на экране (свой, из набора, тематический или обычный). */
@Composable
internal fun rememberIconTint(app: AppInfo): Color? {
    val ctx = LocalContext.current
    if (iconGlassActive() && prefs.liLook == 2 && tintStrength() >= .3f)   // при слабой покраске окно не белое
        return glassTintColor()
    val custom = prefs.iconPack.isNotEmpty() || !AppOverrides.pack(app.pkg).isNullOrEmpty() || AppOverrides.stamp(app.pkg) != 0L
    // стеклянные значки без набора рисуются в родных цветах, даже если выбраны тематические
    val bmp: Bitmap? = if (iconGlassActive() && !custom) {
        val original by produceState<Bitmap?>(null, app.pkg) {
            value = withContext(Dispatchers.Default) {
                runCatching { renderIcon(ctx, app, false, 0, android.graphics.Color.WHITE) }.getOrNull()
            }
        }
        original
    } else rememberAppIconRes(app)?.first?.asAndroidBitmap()
    return remember(bmp) { bmp?.let { dominantIconColor(it) } }
}
