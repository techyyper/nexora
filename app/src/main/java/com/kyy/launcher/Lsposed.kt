package com.kyy.launcher

import android.app.ActivityOptions
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Служебное «приложение» лаунчера: значок LSPosed живёт на экране как обычное приложение. */
const val LSP_PKG = "com.kyy.launcher.lsposed"

/** Модуль CherryPick работает только при включённых LSPosed и самом модуле. */
fun cherryOn() = prefs.simpleMode || (prefs.lspOn && prefs.modCherry)
fun genieOn() = cherryOn() && prefs.animsEnabled && prefs.animIos && !springOn()

fun setLsposed(on: Boolean) {
    // переход из «просто лаунчера»: значки и анимацию не теряем
    if (on && prefs.simpleMode) { prefs.modCherry = true; prefs.simpleMode = false }
    prefs.lspOn = on
    if (on) {
        val placed = parseHome(prefs.homeItems).any { it.appPkg == LSP_PKG } ||
            parseFolders(prefs.folders).any { LSP_PKG in it.pkgs } || LSP_PKG in prefs.dock.pkgs()
        if (!placed) placeLsposed()
    } else {
        homeRemove(LSP_PKG)
        prefs.dock = prefs.dock.delPkg(LSP_PKG)
    }
}

/** Ставим значок в свободную клетку, не накрытую виджетом (снизу вверх), иначе его не взять пальцем. */
private fun placeLsposed() {
    val items = parseHome(prefs.homeItems)
    val pages = prefs.widgetPages.split(";").associate { it.substringBefore(':') to (it.substringAfter(':').toIntOrNull() ?: 0) }
    val widgetIds = prefs.widgets.split(",").toSet()
    val rects = prefs.widgetRects.split(";").map { it.split(":") }.filter { it.size == 5 && it[0] in widgetIds }
    val cw = HomeMetrics.cellW
    val ch = HomeMetrics.cellH
    for (p in 0..8) for (r in HomeMetrics.rowsFor(p) - 1 downTo 0) for (c in 0 until prefs.homeCols) {
        val x = 16f + c * cw
        val y = 12f + r * ch
        val covered = rects.any { w ->
            val v = w.drop(1).map { it.toFloatOrNull() ?: 0f }
            (pages[w[0]] ?: 0) == p && x < v[0] + v[2] && v[0] < x + cw && y < v[1] + v[3] && v[1] < y + ch
        }
        if (!covered && items.none { !it.free && it.page == p && it.covers(c, r) }) {
            prefs.homeItems = (items + HomeItem(items.freshId(LSP_PKG), p, c, r)).compacted().encode()
            return
        }
    }
    homeAdd(LSP_PKG)
}

private fun setCherry(on: Boolean) {
    // при первом включении сразу включаем и значки, и анимацию
    if (on && !prefs.iconGlassOn && !prefs.animIos) {
        prefs.iconGlassOn = true
        if (!springOn()) prefs.animIos = true
    }
    if (on && springOn()) prefs.animIos = false
    prefs.modCherry = on
}

fun MainActivity.openLsposed(): Boolean {
    val i = Intent(this, LsposedActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val o = ActivityOptions.makeCustomAnimation(this, android.R.anim.fade_in, android.R.anim.fade_out)
    return try { startActivity(i, o.toBundle()); true } catch (_: Exception) { false }
}

class LsposedActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        edgeToEdgeTransparent()
        setContent { LauncherTheme { LsposedScreen() } }
    }
}

@Composable
private fun LsposedScreen() {
    var module by rememberSaveable { mutableStateOf("") }
    BackHandler(module != "") { module = "" }
    Surface(Modifier.fillMaxSize(), color = if (glassUi()) Color.Transparent else MaterialTheme.colorScheme.background) {
        if (glassUi()) GlassBackdrop(Modifier.fillMaxSize(), dim = .5f)
        key(module) {
            PageScaffold(
                title = when (module) { "cherry" -> "CherryPick Icons"; "spring" -> "HyperSpring"; "xm" -> "XMorph Clock"; "oxy" -> "Oxygen Customizer"; else -> "LSPosed" },
                onBack = if (module != "") ({ module = "" }) else null
            ) {
                when {
                    module == "cherry" && cherryOn() -> CherryPage()
                    module == "spring" && springMod() -> SpringPage()
                    module == "xm" && xmOn() -> XmPage()
                    module == "oxy" && oxyOn() -> OxygenPage()
                    else -> ModulesPage { module = it }
                }
            }
        }
    }
}

@Composable
private fun ModulesPage(open: (String) -> Unit) {
    val s = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(s.primaryContainer).padding(20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // painterResource не читает adaptive-icon, поэтому собираем кружок из фона и рисунка
        Box(Modifier.size(56.dp).clip(CircleShape).background(colorResource(R.color.lsposed_bg)), contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.lsposed_fg), null, Modifier.requiredSize(84.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column {
            Text("LSPosed включён", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = s.onPrimaryContainer)
            Text(
                "Модули работают внутри лаунчера, root не нужен",
                style = MaterialTheme.typography.bodySmall, color = s.onPrimaryContainer
            )
        }
    }
    Section("Модули")
    SettingsGroup {
        item(onClick = {
            if (prefs.modCherry) open("cherry")
            else Toast.makeText(ctx, "Сначала включите модуль", Toast.LENGTH_SHORT).show()
        }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("CherryPick Icons", style = MaterialTheme.typography.titleMedium, color = s.onSurface)
                    Text(
                        "Liquid Glass значки и анимация CherryPick Genie",
                        style = MaterialTheme.typography.bodySmall, color = s.onSurfaceVariant
                    )
                    if (prefs.modCherry) Text("Нажмите, чтобы настроить", style = MaterialTheme.typography.labelMedium, color = s.primary)
                }
                Spacer(Modifier.width(12.dp))
                Switch(prefs.modCherry, { setCherry(it) })
            }
        }
        item(onClick = {
            if (prefs.modSpring) open("spring")
            else Toast.makeText(ctx, "Сначала включите модуль", Toast.LENGTH_SHORT).show()
        }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("HyperSpring", style = MaterialTheme.typography.titleMedium, color = s.onSurface)
                    Text("Пружинные анимации и стек виджетов", style = MaterialTheme.typography.bodySmall, color = s.onSurfaceVariant)
                    if (prefs.modSpring) Text("Нажмите, чтобы настроить", style = MaterialTheme.typography.labelMedium, color = s.primary)
                }
                Spacer(Modifier.width(12.dp))
                Switch(prefs.modSpring, { prefs.modSpring = it; if (it) setSpringAnim(true) })
            }
        }
        item(onClick = {
            if (prefs.modXm) open("xm")
            else Toast.makeText(ctx, "Сначала включите модуль", Toast.LENGTH_SHORT).show()
        }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("XMorph Clock", style = MaterialTheme.typography.titleMedium, color = s.onSurface)
                    Text("Часы на экране блокировки", style = MaterialTheme.typography.bodySmall, color = s.onSurfaceVariant)
                }
                Spacer(Modifier.width(12.dp))
                Switch(prefs.modXm, { prefs.modXm = it })
            }
        }
        item(onClick = {
            if (prefs.modOxy) open("oxy")
            else Toast.makeText(ctx, "Сначала включите модуль", Toast.LENGTH_SHORT).show()
        }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Oxygen Customizer", style = MaterialTheme.typography.titleMedium, color = s.onSurface)
                    Text("Фон баннера «О лаунчере»", style = MaterialTheme.typography.bodySmall, color = s.onSurfaceVariant)
                }
                Spacer(Modifier.width(12.dp))
                Switch(prefs.modOxy, { prefs.modOxy = it })
            }
        }
    }
}

@Composable
private fun SpringPage() {
    Section("Анимации")
    SettingsGroup {
        if (!prefs.animsEnabled) toggle("Анимации лаунчера", false, "Сейчас все анимации выключены") { prefs.animsEnabled = it }
        toggle("Анимации HyperSpring", prefs.springAnim, "Выключают CherryPick Genie: вместе они не работают") { setSpringAnim(it) }
        if (prefs.springAnim) {
            block("Открытие приложений") {
                ConnectedChoice(listOf("hyper" to "HyperOS", "genie" to "Genie", "ios26" to "iOS 26", "depth" to "Depth"), prefs.springStyle) { prefs.springStyle = it }
            }
            if (prefs.springStyle == "hyper") slider("Отскок", "${prefs.springBounce}%", prefs.springBounce.toFloat(), 0f..100f) { prefs.springBounce = it.toInt() }
            if (prefs.springStyle == "genie") slider("Толщина начала", "${prefs.hsGenieWidth}%", prefs.hsGenieWidth.toFloat(), 100f..400f) { prefs.hsGenieWidth = (it / 10f).toInt() * 10 }
            slider("Скорость", "${prefs.animSpeed}%", prefs.animSpeed.toFloat(), 50f..200f) { prefs.animSpeed = it.toInt() }
            toggle("Значки расступаются", prefs.hsPush, "Соседние значки и виджеты отъезжают от того, из которого открывается приложение") { prefs.hsPush = it }
            if (prefs.hsPush) slider("Сила расступания", "${prefs.hsPushStrength}%", prefs.hsPushStrength.toFloat(), 10f..100f) { prefs.hsPushStrength = it.toInt() }
            slider("Зум обоев", "${prefs.springZoom}%", prefs.springZoom.toFloat(), 0f..100f) { prefs.springZoom = it.toInt() }
        }
    }
    HintText("Ещё включаются: проседание значков при нажатии, пружинное открытие папок и зум при разблокировке.")
    Section("Стек виджетов")
    HintText("Перетащите один виджет на другой, подождите 2 секунды до появления тени и отпустите. Листается свайпом вверх или вниз.")
    ModuleBackupSection(ModuleSettings.SPRING)
}

@Composable
private fun CherryPage() {
    CherryIconsSettings()
    CherryAnimSettings()
    ModuleBackupSection(ModuleSettings.CHERRY)
}

@Composable
fun CherryIconsSettings() {
    Section("Жидкие иконки")
    SettingsGroup {
        toggle(
            "Жидкие иконки", prefs.iconGlassOn,
            "Каждая иконка становится плиткой из жидкого стекла, как папки, но спокойнее"
        ) { prefs.iconGlassOn = it }
        if (prefs.iconGlassOn) {
            block("Вид") {
                ConnectedChoice(listOf("0" to "Обычные", "1" to "Прозрачные", "2" to "Тонированные"), "${prefs.liLook}") { prefs.liLook = it.toInt() }
            }
            block("Материал") {
                ConnectedChoice(listOf("1" to "Liquid Glass", "0" to "Матовое", "2" to "Только цвет"), "${prefs.liMaterial}") { prefs.liMaterial = it.toInt() }
            }
            slider("Матовость", "${prefs.liFrost}", prefs.liFrost.toFloat(), 0f..100f) { prefs.liFrost = it.toInt() }
            if (prefs.liLook == 2) {
                toggle("Оттенок из палитры обоев", prefs.liHueAuto) { prefs.liHueAuto = it }
                if (!prefs.liHueAuto) slider("Оттенок", if (prefs.liHue < 0) "авто" else "${prefs.liHue}", prefs.liHue.toFloat(), 0f..360f) { prefs.liHue = it.toInt() }
                slider("Сила покраски", "${prefs.liStrength}%", prefs.liStrength.toFloat(), 0f..100f) { prefs.liStrength = it.toInt() }
                slider("Яркость", if (prefs.liBright < 0) "авто" else "${prefs.liBright}", prefs.liBright.toFloat(), 0f..100f) { prefs.liBright = it.toInt() }
            }
            slider("Размытие", if (prefs.liBlur < 0) "авто" else "${prefs.liBlur}", prefs.liBlur.toFloat(), 0f..50f) { prefs.liBlur = it.toInt() }
            slider("Преломление", if (prefs.liRefraction < 0) "авто" else "${prefs.liRefraction}", prefs.liRefraction.toFloat(), 0f..450f) { prefs.liRefraction = it.toInt() }
            slider("Ширина кромки", if (prefs.liEdge < 0) "авто" else "${prefs.liEdge}", prefs.liEdge.toFloat(), 0f..300f) { prefs.liEdge = it.toInt() }
            slider("Блик на кромке", if (prefs.liHighlight < 0) "авто" else "${prefs.liHighlight}", prefs.liHighlight.toFloat(), 0f..300f) { prefs.liHighlight = it.toInt() }
            slider("Дисперсия", if (prefs.liDispersion < 0) "авто" else "${prefs.liDispersion}", prefs.liDispersion.toFloat(), 0f..300f) { prefs.liDispersion = it.toInt() }
            slider("Сочность линзы", if (prefs.liVibrancy < 0) "авто" else "${prefs.liVibrancy}", prefs.liVibrancy.toFloat(), 0f..400f) { prefs.liVibrancy = it.toInt() }
            if (prefs.liLook != 2) slider("Плотность плашки", if (prefs.liOpacity < 0) "авто" else "${prefs.liOpacity}", prefs.liOpacity.toFloat(), -1f..100f) { prefs.liOpacity = it.toInt() }
            slider("Насыщенность плашки", if (prefs.liSaturation < 0) "авто" else "${prefs.liSaturation}", prefs.liSaturation.toFloat(), 0f..200f) { prefs.liSaturation = it.toInt() }
            slider("Осветление", if (prefs.liLightening < 0) "авто" else "${prefs.liLightening}", prefs.liLightening.toFloat(), 0f..100f) { prefs.liLightening = it.toInt() }
            slider("Свечение", if (prefs.liBloom < 0) "авто" else "${prefs.liBloom}", prefs.liBloom.toFloat(), 0f..100f) { prefs.liBloom = it.toInt() }
            slider("Разлёт свечения", if (prefs.liSpread < 0) "авто" else "${prefs.liSpread}", prefs.liSpread.toFloat(), 0f..100f) { prefs.liSpread = it.toInt() }
        }
    }
    if (Build.VERSION.SDK_INT < 33) {
        Section("Жидкие иконки")
        HintText("Нужен Android 13 или новее")
    }
}

@Composable
fun CherryAnimSettings() {
    Section("Анимация")
    SettingsGroup {
        if (!prefs.animsEnabled) {
            toggle("Анимации лаунчера", false, "Сейчас все анимации выключены") { prefs.animsEnabled = it }
        }
        toggle(
            "Анимация CherryPick Genie", prefs.animIos,
            "Окно вытягивается из иконки «джинном», как в модуле CherryPick. Выключено — обычная анимация Pixel"
        ) { setGenieAnim(it) }
        if (prefs.animIos) slider(
            "Сила искривления", "${prefs.genieStrength}%", prefs.genieStrength.toFloat(), 0f..200f
        ) { prefs.genieStrength = (it / 5f).toInt() * 5 }
        if (prefs.animIos) slider(
            "Скругление в полёте", "${prefs.genieCorner}%", prefs.genieCorner.toFloat(), 0f..50f
        ) { prefs.genieCorner = it.toInt() }
    }
}
