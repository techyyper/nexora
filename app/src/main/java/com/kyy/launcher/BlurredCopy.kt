package com.kyy.launcher

import android.graphics.Bitmap
import android.util.LruCache
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Один раз размытая копия картинки стекла. Рисовать готовую картинку намного дешевле,
 * чем размывать фон заново в каждом кадре. Обращаться только из главного потока.
 */
internal object BlurredCopy {
    // у меню, значков, дока и папок разная сила размытия, поэтому копий несколько
    private val cache = LruCache<Pair<Bitmap, Float>, Bitmap>(6)

    /** [sigma] — сила размытия в пикселях экрана; картинка растянута на экран как ContentScale.Crop. */
    fun get(src: Bitmap, sigma: Float, screenW: Int, screenH: Int): Bitmap {
        val key = src to sigma
        cache.get(key)?.let { return it }
        val scale = max(screenW.toFloat() / src.width, screenH.toFloat() / src.height)
        val inBitmap = sigma / scale
        val k = max(1f, inBitmap / 6f)
        val out = runCatching {
            val w = (src.width / k).roundToInt().coerceAtLeast(1)
            val h = (src.height / k).roundToInt().coerceAtLeast(1)
            val small = Bitmap.createScaledBitmap(src, w, h, true).copy(Bitmap.Config.ARGB_8888, true)
            WallSnap.boxBlur(small, (inBitmap / k - .5f).roundToInt().coerceAtLeast(1))
            small
        }.getOrDefault(src)
        cache.put(key, out)
        return out
    }
}
