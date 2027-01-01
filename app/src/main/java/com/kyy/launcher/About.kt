package com.kyy.launcher

import android.app.ActivityManager
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.StatFs
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val CardColor = Color(0xFF1B1B1F)

private fun cameras(c: Context): String = try {
    val cm = c.getSystemService(CameraManager::class.java)
    var back = 0
    var front = 0
    cm.cameraIdList.forEach { id ->
        val ch = cm.getCameraCharacteristics(id)
        val size = ch.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
        val mp = if (size == null) 0 else Math.round(size.width.toLong() * size.height / 1_000_000f)
        when (ch.get(CameraCharacteristics.LENS_FACING)) {
            CameraCharacteristics.LENS_FACING_BACK -> back = maxOf(back, mp)
            CameraCharacteristics.LENS_FACING_FRONT -> front = maxOf(front, mp)
        }
    }
    "Задняя $back МП\nФронтальная $front МП"
} catch (_: Exception) { "Нет данных" }

private fun ram(c: Context): String {
    val info = ActivityManager.MemoryInfo()
    c.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
    return "${Math.ceil(info.totalMem / 1073741824.0).toInt()} ГБ"
}

@Composable
private fun InfoRow(name: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, color = Color.White, fontSize = 17.sp)
        Text(value, color = Color.White.copy(.7f), fontSize = 15.sp, textAlign = TextAlign.End, modifier = Modifier.weight(1f).padding(start = 16.dp))
    }
}

@Composable
fun AboutPage() {
    val c = LocalContext.current
    val s = MaterialTheme.colorScheme
    val version = remember {
        try { c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "" } catch (_: Exception) { "" }
    }
    val device = remember {
        android.provider.Settings.Global.getString(c.contentResolver, "device_name") ?: Build.MODEL
    }
    val disk = remember { StatFs(android.os.Environment.getDataDirectory().path) }
    val total = disk.totalBytes / 1e9
    val used = (disk.totalBytes - disk.availableBytes) / 1e9
    val chip = remember {
        if (Build.VERSION.SDK_INT >= 31) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else Build.HARDWARE
    }
    var news by remember { mutableStateOf(false) }
    var taps by remember { mutableIntStateOf(0) }
    var egg by remember { mutableStateOf(false) }
    if (egg) EggVideo { egg = false }
    if (news) AlertDialog(
        onDismissRequest = { news = false },
        title = { Text("Что нового") },
        text = { Text("• Новый значок\n• Растягивание значков и папок пальцем\n• Вкладки категорий в меню приложений\n• Пин-код и отпечаток для настроек\n• Переключатель «Стекло / Размытие»\n• Новая страница «О лаунчере»\n• Режим редактирования и настройки списком\n• Своё жидкое стекло и размытие при листании") },
        confirmButton = { TextButton(onClick = { news = false }) { Text("Понятно") } }
    )

    // большая карточка с переливом и стеклянными сферами
    Box(Modifier.fillMaxWidth().height(380.dp).clip(RoundedCornerShape(36.dp))) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            drawRect(Brush.verticalGradient(listOf(Color(0xFF12093A), Color(0xFF5A35C8), Color(0xFFE477D8), Color(0xFF1A1145))))
            fun orb(x: Float, y: Float, r: Float, a: Color, b: Color) {
                drawCircle(Brush.linearGradient(listOf(a.copy(.55f), b), Offset(x, y - r), Offset(x, y + r)), r, Offset(x, y))
            }
            orb(w * .80f, h * .66f, w * .42f, Color(0xFF6A3BFF), Color(0xFF20C8FF))
            orb(w * .12f, h * 1.05f, w * .48f, Color(0xFFFF4FA0), Color(0xFF7A2BFF))
            drawCircle(Color(0xFFFFD84D), w * .045f, Offset(w * .78f, h * .24f))
        }
        Text(Build.MANUFACTURER + " " + Build.MODEL, color = Color.White.copy(.75f), fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 24.dp))
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Lumi Launcher", color = Color.White, fontSize = 40.sp)
            Text(version, color = Color.White.copy(.8f), fontSize = 20.sp)
        }
        Text("Проверьте, что нового", color = Color.White, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp)
                .clip(CircleShape).background(Color.White.copy(.16f)).clickable { news = true }.padding(horizontal = 20.dp, vertical = 10.dp))
    }

    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f).height(130.dp).clip(RoundedCornerShape(28.dp)).background(CardColor).padding(18.dp),
            verticalArrangement = Arrangement.SpaceBetween) {
            Box(Modifier.size(width = 18.dp, height = 30.dp).clip(RoundedCornerShape(5.dp)).background(s.primary))
            Column {
                Text("Имя устройства", color = Color.White.copy(.7f), fontSize = 13.sp)
                Text(device, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        Column(Modifier.weight(1f).height(130.dp).clip(RoundedCornerShape(28.dp)).background(CardColor).padding(18.dp),
            verticalArrangement = Arrangement.SpaceBetween) {
            Box(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(Color.White.copy(.15f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth((used / total).toFloat().coerceIn(0f, 1f)).background(s.primary))
            }
            Column {
                Text("Хранилище", color = Color.White.copy(.7f), fontSize = 13.sp)
                Text("%.0f / %.0f ГБ".format(used, total), color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }

    Spacer(Modifier.height(12.dp))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(CardColor).padding(horizontal = 20.dp, vertical = 8.dp)) {
        InfoRow("Процессор", chip)
        InfoRow("Оперативная память", ram(c))
        InfoRow("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        InfoRow("Камеры", cameras(c))
    }

    Spacer(Modifier.height(12.dp))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(CardColor).padding(horizontal = 20.dp, vertical = 8.dp)) {
        Box(Modifier.fillMaxWidth().clickable { if (++taps >= 10) { taps = 0; egg = true } }) { InfoRow("Владелец", "HyperTech") }
        InfoRow("Вдохновитель", "KyyrickTech")
        Text("Бета-версия, возможны баги. Основан на коде Material Launcher (лицензия MIT)",
            color = Color.White.copy(.55f), fontSize = 12.sp, modifier = Modifier.padding(vertical = 12.dp))
    }
}
