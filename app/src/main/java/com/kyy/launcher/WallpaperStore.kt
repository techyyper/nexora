package com.kyy.launcher

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.view.WindowManager
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File

/**
 * Обои, установленные лаунчером. Чёткая копия хранится у нас: её преломляет стекло и показывает
 * экран блокировки, а в систему для главного экрана уходит размытая. Разрешения на чтение обоев не нужны.
 */
object WallpaperStore {
    private fun sp(c: Context) = c.getSharedPreferences("wallpaper_store", Context.MODE_PRIVATE)
    private fun file(c: Context) = File(c.filesDir, "wp_sharp.jpg")

    fun blur(c: Context) = sp(c).getInt("blur", 50)
    fun dim(c: Context) = sp(c).getInt("dim", 0)
    /** Где размывать и затемнять: 1 главный, 2 блокировка, 3 везде. */
    fun where(c: Context) = sp(c).getInt("where", 1)

    /** Свои обои есть, пока их не убрали: от системных обоев это не зависит. */
    fun active(c: Context) = file(c).exists()

    fun stamp(c: Context): Long = file(c).lastModified()

    fun sharp(c: Context): Bitmap? = if (active(c)) BitmapFactory.decodeFile(file(c).path) else null

    private val cache = java.util.concurrent.ConcurrentHashMap<Int, Pair<String, Bitmap>>()

    /** Уже готовая картинка, без чтения с диска. */
    fun peek(screenBit: Int): Bitmap? = cache[screenBit]?.second

    /** Фон для экрана: 1 главный, 2 блокировка. Вызывать не из главного потока. */
    @Synchronized
    fun image(c: Context, screenBit: Int): Bitmap? {
        if (!active(c)) { cache.clear(); return null }
        val on = where(c) and screenBit != 0
        val key = "${stamp(c)} $on ${blur(c)} ${dim(c)}"
        cache[screenBit]?.let { if (it.first == key) return it.second }
        val src = sharp(c) ?: return null
        return render(c, src, screenBit).also { cache[screenBit] = key to it }
    }

    fun clear(c: Context) {
        file(c).delete()
        cache.clear()
        WallSnap.invalidate()
    }

    @Suppress("DEPRECATION")
    private fun screen(c: Context): Pair<Int, Int> {
        val wm = c.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        if (Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds.let { return it.width() to it.height() }
        val p = android.graphics.Point().also { wm.defaultDisplay.getRealSize(it) }
        return p.x to p.y
    }

    /** Обрезка по центру под экран, чтобы стекло совпадало с обоями. */
    private fun crop(c: Context, src: Bitmap): Bitmap {
        val (w, h) = screen(c)
        val k = maxOf(w.toFloat() / src.width, h.toFloat() / src.height)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val m = android.graphics.Matrix()
        m.setScale(k, k)
        m.postTranslate((w - src.width * k) / 2f, (h - src.height * k) / 2f)
        android.graphics.Canvas(out).drawBitmap(src, m, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        return out
    }

    /** Картинка для экрана [screenBit]: с эффектами, если они на нём включены. */
    private fun render(c: Context, src: Bitmap, screenBit: Int): Bitmap {
        if (where(c) and screenBit == 0) return src
        val amount = blur(c)
        val dark = dim(c)
        if (amount <= 0 && dark <= 0) return src
        val out = if (amount > 0) {
            val small = Bitmap.createScaledBitmap(src, (src.width / 4).coerceAtLeast(1), (src.height / 4).coerceAtLeast(1), true)
                .copy(Bitmap.Config.ARGB_8888, true)
            WallSnap.boxBlur(small, (amount / 8).coerceAtLeast(1))
            Bitmap.createScaledBitmap(small, src.width, src.height, true).copy(Bitmap.Config.ARGB_8888, true)
        } else src.copy(Bitmap.Config.ARGB_8888, true)
        if (dark > 0) android.graphics.Canvas(out).drawColor(android.graphics.Color.argb(dark * 255 / 100, 0, 0, 0))
        return out
    }

    private fun push(c: Context, sharp: Bitmap, target: Int) {
        val wm = WallpaperManager.getInstance(c)
        if (target and 2 != 0) wm.setBitmap(render(c, sharp, 2), null, true, WallpaperManager.FLAG_LOCK)
        if (target and 1 != 0) {
            wm.setBitmap(render(c, sharp, 1), null, true, WallpaperManager.FLAG_SYSTEM)
        }
    }

    /** target: 1 главный, 2 блокировка, 3 оба. Вызывать не из главного потока. */
    @Synchronized
    fun apply(c: Context, src: Bitmap, target: Int = 3) {
        val full = crop(c, src)
        if (target and 1 != 0) {
            file(c).outputStream().use { full.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            sp(c).edit().putBoolean("lock", target == 3).commit()
        }
        push(c, full, target)
        if (target and 1 != 0) WallSnap.clearSaved(c)   // стекло берёт новые обои, а не старую отдельную картинку
    }

    /** Меняет размытие, затемнение или место и переустанавливает обои. false, если обои лаунчера не выбраны. */
    @Synchronized
    fun setEffect(c: Context, key: String, value: Int): Boolean {
        val s = sharp(c)
        sp(c).edit().putInt(key, value).commit()
        if (s == null) return false
        push(c, s, if (sp(c).getBoolean("lock", false)) 3 else 1)
        WallSnap.invalidate()
        return true
    }

    fun applyUri(c: Context, uri: Uri): Boolean = try {
        val (w, h) = screen(c)
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        var k = 1
        while (o.outWidth / (k * 2) >= w && o.outHeight / (k * 2) >= h) k *= 2
        val o2 = BitmapFactory.Options().apply { inSampleSize = k }
        val bmp = c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o2) }
        if (bmp != null) { apply(c, bmp); true } else false
    } catch (_: Throwable) { false }
}

/** Обои лаунчера внутри его окна. Пока не выбраны, ничего не рисует и видны системные. */
@androidx.compose.runtime.Composable
fun LauncherWall(screenBit: Int, modifier: androidx.compose.ui.Modifier) {
    val ctx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val rev = WallSnap.revision
    val img = androidx.compose.runtime.produceState(WallpaperStore.peek(screenBit), rev) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                WallpaperStore.image(ctx, screenBit).also { WallpaperStore.image(ctx, 3 - screenBit) }
            }.getOrNull()
        }
    }.value ?: return
    androidx.compose.foundation.Image(
        img.asImageBitmap(), null, modifier,
        contentScale = androidx.compose.ui.layout.ContentScale.Crop
    )
}
