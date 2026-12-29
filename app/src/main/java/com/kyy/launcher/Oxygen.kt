// Замена фона на странице «О лаунчере»: идея из Oxygen Customizer, код свой.
package com.kyy.launcher

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File

fun oxyOn() = prefs.lspOn && prefs.modOxy

private fun bannerFile(ctx: Context) = File(ctx.filesDir, "about_banner.img")

/** Копируем выбранную картинку к себе: доступ к чужому файлу после перезапуска пропадает. */
private fun saveBanner(ctx: Context, uri: Uri): Boolean = try {
    val tmp = File(ctx.filesDir, "about_banner.tmp")
    ctx.contentResolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { i.copyTo(it) } }
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(tmp.path, o)
    (o.outWidth > 0 && tmp.renameTo(bannerFile(ctx))).also { if (!it) tmp.delete() }
} catch (_: Exception) { false }

@Composable
fun AboutBanner(version: String?, onTap: () -> Unit = {}) {
    val ctx = LocalContext.current
    val image = remember(prefs.bannerStamp, oxyOn()) {
        val f = bannerFile(ctx)
        if (!oxyOn() || !f.exists()) null else runCatching {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, o)
            var k = 1
            while (maxOf(o.outWidth, o.outHeight) / k > 2000) k *= 2
            BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = k })?.asImageBitmap()
        }.getOrNull()
    }
    val shadow = TextStyle(shadow = Shadow(Color.Black.copy(.3f), blurRadius = 14f))
    Box(
        Modifier.fillMaxWidth().aspectRatio(1f).clip(rc(40))
            .background(Brush.verticalGradient(listOf(Color(0xFF1F6FD1), Color(0xFF7FC4F2), Color(0xFF1C8C9E))))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onTap)
    ) {
        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Material", fontSize = 52.sp, fontWeight = FontWeight.Bold, color = Color.White, style = shadow)
            Text("Launcher", fontSize = 52.sp, fontWeight = FontWeight.Bold, color = Color.White, style = shadow)
            if (version != null) Text(version, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White, style = shadow)
        }
        Text(
            "Лаунчер в бете", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, style = shadow,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp).clip(CircleShape)
                .background(Color.White.copy(alpha = .28f)).border(1.dp, Color.White.copy(alpha = .55f), CircleShape)
                .padding(horizontal = 28.dp, vertical = 14.dp)
        )
    }
}

@Composable
fun OxygenPage() {
    val ctx = LocalContext.current
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            if (saveBanner(ctx, uri)) prefs.bannerStamp++
            else Toast.makeText(ctx, "Не удалось загрузить изображение", Toast.LENGTH_SHORT).show()
        }
    }
    AboutBanner(version)
    Section("Фон баннера «О лаунчере»")
    SettingsGroup {
        action("Выбрать картинку", "Из галереи или файлов") { pick.launch("image/*") }
        action("Вернуть стандартный фон") { bannerFile(ctx).delete(); prefs.bannerStamp++ }
    }
}
