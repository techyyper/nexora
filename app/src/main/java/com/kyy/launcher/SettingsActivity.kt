package com.kyy.launcher

import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Menu
import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Create
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Settings as SettingsIcon
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsActivity : ComponentActivity() {
    val tick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        edgeToEdgeTransparent()
        setContent { LauncherTheme { SettingsScreen(this) } }
    }

    override fun onResume() { super.onResume(); tick.intValue++ }
}

fun isDefaultLauncher(a: Activity): Boolean {
    val ri = a.packageManager.resolveActivity(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY
    )
    return ri?.activityInfo?.packageName == a.packageName
}

fun defaultAction(a: Activity, isDef: Boolean, l: ManagedActivityResultLauncher<Intent, ActivityResult>) {
    try {
        if (!isDef && Build.VERSION.SDK_INT >= 29) {
            val rm = a.getSystemService(RoleManager::class.java)
            if (rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                l.launch(rm.createRequestRoleIntent(RoleManager.ROLE_HOME))
                return
            }
        }
        l.launch(Intent(Settings.ACTION_HOME_SETTINGS))
    } catch (e: Exception) {
        try { a.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)) } catch (_: Exception) {}
    }
}

// ---------- строительные блоки ----------

/** Подпись раздела над группой настроек. */
@Composable
fun Section(t: String) = Text(
    t, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(start = 16.dp, top = 26.dp, bottom = 10.dp)
)

@Composable
fun HintText(t: String, modifier: Modifier = Modifier) = Text(
    t, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = modifier.padding(top = 8.dp)
)

internal class GroupRow(val onClick: (() -> Unit)?, val content: @Composable ColumnScope.() -> Unit)

/** Набор строк одной группы. Первая и последняя получают крупные углы, средние почти прямые, как в M3 Expressive. */
class GroupBuilder {
    private val list = mutableListOf<GroupRow>()
    internal val count get() = list.size
    internal fun rowAt(i: Int) = list[i]

    /** Своя строка. Если задан onClick, вся плашка нажимается. */
    fun item(onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
        list += GroupRow(onClick, content)
    }

    /** Переключатель. */
    fun toggle(title: String, value: Boolean, sub: String? = null, onChange: (Boolean) -> Unit) =
        item(onClick = { onChange(!value) }) { ToggleContent(title, value, sub, onChange) }

    /** Ползунок со значением. */
    fun slider(
        title: String, label: String, value: Float, range: ClosedFloatingPointRange<Float>,
        onChange: (Float) -> Unit
    ) = item { SliderRow(title, label, value, range, onChange) }

    /** Заголовок, под ним любой выбор, внизу необязательная подсказка. */
    fun block(title: String, hint: String? = null, content: @Composable ColumnScope.() -> Unit) = item {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(12.dp))
        content()
        if (hint != null) HintText(hint)
    }

    /** Нажимаемая строка-действие (сброс, выбор файла и т. п.). */
    fun action(title: String, sub: String? = null, danger: Boolean = false, onClick: () -> Unit) =
        item(onClick) {
            val s = MaterialTheme.colorScheme
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = if (danger) s.error else s.primary)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = s.onSurfaceVariant)
        }

    /** Пункт навигации с цветной фигурой-значком. */
    fun nav(
        icon: ImageVector?, glyph: String?, shape: String, tone: Int,
        title: String, sub: String, onClick: () -> Unit
    ) = item(onClick) { NavContent(icon, glyph, shape, tone, title, sub) }
}

@Composable
fun SettingsGroup(build: GroupBuilder.() -> Unit) {
    val s = MaterialTheme.colorScheme
    val g = GroupBuilder().apply(build)
    val k = prefs.corner / 100f
    val big = (28 * k).dp
    // Lumi: каждая строка — отдельная плитка с тонкой светлой кромкой
    val glass = glassUi()
    val shape = RoundedCornerShape(big)
    CompositionLocalProvider(LocalContentColor provides s.onSurface) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (i in 0 until g.count) {
                val r = g.rowAt(i)
                val oc = r.onClick
                Column(
                    Modifier.fillMaxWidth().clip(shape)
                        .background(if (glass) Color.White.copy(alpha = .09f) else s.surfaceContainer)
                        .border(1.dp, Brush.verticalGradient(listOf(s.primary.copy(alpha = .45f), Color.White.copy(alpha = .06f))), shape)
                        .then(if (oc != null) Modifier.clickable(onClick = oc) else Modifier)
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                ) { r.content(this) }
            }
        }
    }
}

/** Пары «фон / содержимое» для цветных значков: 0 — основной, 1 — вторичный, 2 — третичный. */
private fun toneColors(tone: Int, s: ColorScheme): Pair<Color, Color> = when (tone) {
    1 -> s.secondaryContainer to s.onSecondaryContainer
    2 -> s.tertiaryContainer to s.onTertiaryContainer
    else -> s.primaryContainer to s.onPrimaryContainer
}

@Composable
private fun NavContent(icon: ImageVector?, glyph: String?, shape: String, tone: Int, title: String, sub: String) {
    val s = MaterialTheme.colorScheme
    val (bg, fg) = toneColors(tone, s)
    Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(52.dp).clip(shapeOf(shape)).background(bg),
            contentAlignment = Alignment.Center
        ) {
            if (icon != null) Icon(icon, null, tint = fg)
            else Text(glyph ?: "", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = fg)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = s.onSurface)
            Text(sub, style = MaterialTheme.typography.bodyMedium, color = s.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = s.onSurfaceVariant)
    }
}

@Composable
private fun ToggleContent(title: String, v: Boolean, sub: String?, c: (Boolean) -> Unit) {
    val s = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = s.onSurface)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = s.onSurfaceVariant)
        }
        Switch(v, c, thumbContent = {
            Icon(if (v) Icons.Rounded.Check else Icons.Rounded.Close, null, Modifier.size(SwitchDefaults.IconSize))
        })
    }
}

@Composable
fun SliderRow(
    title: String, label: String, value: Float, range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    val s = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = s.onSurface)
        Text(
            label, color = s.onPrimaryContainer, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            modifier = Modifier.clip(CircleShape).background(s.primaryContainer).padding(horizontal = 12.dp, vertical = 5.dp)
        )
    }
    M3Slider(value, onChange, range)
}

/** Кнопка внутри блока (когда нужна именно кнопка, а не строка-действие). */
@Composable
fun TonalAction(text: String, onClick: () -> Unit) =
    FilledTonalButton(onClick = onClick, shape = rc(20)) { Text(text) }

/** Выбор из нескольких вариантов в одну строку: соединённые кнопки, выбранная — круглая и плотная. */
@Composable
fun ConnectedChoice(opts: List<Pair<String, String>>, sel: String, on: (String) -> Unit) {
    val s = MaterialTheme.colorScheme
    val k = prefs.corner / 100f
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        opts.forEach { (key, label) ->
            val picked = key == sel
            val corner by animateDpAsState(((if (picked) 24 else 10) * k).dp, spring(0.7f, 600f), label = "corner")
            val bg by animateColorAsState(if (picked) s.primary else s.surfaceContainerHighest, label = "bg")
            val fg by animateColorAsState(if (picked) s.onPrimary else s.onSurfaceVariant, label = "fg")
            Box(
                Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(corner)).background(bg)
                    .clickable { on(key) }.padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label, color = fg, fontWeight = FontWeight.Medium, fontSize = 14.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun Chips(opts: List<Pair<String, String>>, sel: String, on: (String) -> Unit) = Row(
    Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)
) {
    opts.forEach { (k, l) -> ChoiceChip(l, k == sel) { on(k) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WrapChips(opts: List<Pair<String, String>>, sel: String, on: (String) -> Unit) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
) {
    opts.forEach { (k, l) -> ChoiceChip(l, k == sel) { on(k) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShapeChips(sel: String, on: (String) -> Unit) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
) {
    val s = MaterialTheme.colorScheme
    ShapeNames.forEach { (k, l) ->
        ChoiceChip(l, k == sel, leading = {
            Box(Modifier.size(18.dp).clip(shapeOf(k)).background(if (k == sel) s.onPrimary else s.primary))
        }) { on(k) }
    }
}

@Composable
fun ColorDots(
    sel: String, autoKey: String, autoLabel: String, mono: Boolean = false,
    onCustom: (() -> Unit)? = null, on: (String) -> Unit
) = Row(
    Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    val s = MaterialTheme.colorScheme
    @Composable
    fun Dot(k: String, v: Long, ring: Boolean) {
        val c = Color(v)
        val picked = k == sel
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(c)
                .then(if (ring && !picked) Modifier.border(1.dp, s.outlineVariant, CircleShape) else Modifier)
                .clickable { on(k) },
            contentAlignment = Alignment.Center
        ) {
            if (picked) Icon(Icons.Rounded.Check, null, tint = if (c.luminance() > .5f) Color.Black else Color.White)
        }
    }
    ChoiceChip(autoLabel, sel == autoKey) { on(autoKey) }
    Palette.forEach { (k, v) -> Dot(k, v, false) }
    if (mono) {
        // чёрный / серый / белый: у светлых кружков нужна тонкая обводка, чтобы они не сливались с фоном
        listOf("mono_black" to 0xFF121212, "mono_gray" to 0xFF9E9E9E, "mono_white" to 0xFFF7F7F7).forEach { (k, v) -> Dot(k, v, true) }
    }
    if (onCustom != null) {
        // любой цвет: радужный кружок открывает колесо; если свой цвет выбран, кружок залит им
        val own = parseCustomColor(sel)?.let { Color(it) }
        val rainbow = androidx.compose.ui.graphics.Brush.sweepGradient(
            (0..360 step 60).map { Color(android.graphics.Color.HSVToColor(floatArrayOf(it.toFloat(), 1f, 1f))) }
        )
        Box(
            Modifier.size(44.dp).clip(CircleShape)
                .then(if (own != null) Modifier.background(rainbow).padding(4.dp).clip(CircleShape).background(own) else Modifier.background(rainbow))
                .clickable { onCustom() },
            contentAlignment = Alignment.Center
        ) {
            if (own != null) Icon(Icons.Rounded.Check, null, tint = if (own.copy(alpha = 1f).luminance() > .5f) Color.Black else Color.White)
            else Icon(Icons.Rounded.Add, null, tint = Color.White)
        }
    }
}

@Composable
fun BetaBadge() {
    val s = MaterialTheme.colorScheme
    Text(
        "beta", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = s.onTertiaryContainer,
        modifier = Modifier.clip(CircleShape).background(s.tertiaryContainer).padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

/** Образец иконок: показывает выбранную форму, цвет, размер и подписи. Живёт только на странице «Иконки». */
@Composable
fun SettingsPreview() {
    val s = MaterialTheme.colorScheme
    val sz = prefs.iconSize.coerceIn(40, 64).dp
    Row(
        Modifier.fillMaxWidth().clip(rc(28)).background(s.surfaceContainerLow).padding(vertical = 20.dp, horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        listOf(
            Icons.Rounded.Phone to "Звонки", Icons.Rounded.Email to "Почта", Icons.Rounded.Place to "Карты",
            Icons.Rounded.Star to "Избранное", Icons.Rounded.SettingsIcon to "Настройки"
        ).forEach { (ic, name) ->
            val (fg, bg) = if (prefs.iconMode == "themed") themedColors(s, "preview.$name") else s.onSecondaryContainer to s.secondaryContainer
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Box(Modifier.size(sz).clip(shapeOf(prefs.iconShape)).background(bg), contentAlignment = Alignment.Center) {
                    Icon(ic, null, tint = fg)
                }
                if (prefs.showLabels) {
                    Text(
                        name, color = s.onSurfaceVariant, fontSize = 11.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
    }
}

/** Образец темы: четыре фигуры в основных цветах палитры, меняются сразу при выборе. */
@Composable
fun ThemePreview() {
    val s = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(rc(28)).background(s.surfaceContainerLow).padding(vertical = 22.dp, horizontal = 12.dp),
        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically
    ) {
        @Composable
        fun Swatch(shape: String, bg: Color, fg: Color, ic: ImageVector, size: Int) {
            Box(Modifier.size(size.dp).clip(shapeOf(shape)).background(bg), contentAlignment = Alignment.Center) {
                Icon(ic, null, tint = fg)
            }
        }
        Swatch("cookie", s.primary, s.onPrimary, Icons.Rounded.Home, 72)
        Swatch("flower", s.secondaryContainer, s.onSecondaryContainer, Icons.Rounded.Star, 60)
        Swatch("scallop", s.tertiaryContainer, s.onTertiaryContainer, Icons.Rounded.Lock, 68)
        Swatch("clover", s.surfaceContainerHighest, s.onSurfaceVariant, Icons.Rounded.Create, 56)
    }
}

/** Образец шрифта: показывает выбранную гарнитуру и жирность. */
@Composable
fun FontPreview() {
    val s = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().clip(rc(28)).background(s.primaryContainer).padding(24.dp)
    ) {
        Text("Aa", style = MaterialTheme.typography.displayMedium, color = s.onPrimaryContainer)
        Spacer(Modifier.height(6.dp))
        Text(
            "Съешь ещё этих мягких французских булок, да выпей чаю",
            style = MaterialTheme.typography.bodyLarge, color = s.onPrimaryContainer
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "0123456789  The quick brown fox",
            style = MaterialTheme.typography.labelLarge, color = s.onPrimaryContainer.copy(alpha = .75f)
        )
    }
}

// ---------- каркас экрана ----------

/** Страница с большим сворачивающимся заголовком. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageScaffold(
    title: String, onBack: (() -> Unit)?, badge: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val s = MaterialTheme.colorScheme
    val behavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(behavior.nestedScrollConnection),
        containerColor = if (glassUi()) Color.Transparent else s.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(s.primary))
                        Spacer(Modifier.width(8.dp))
                        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = s.onSurface, fontWeight = FontWeight.Bold)
                        if (badge) {
                            Spacer(Modifier.width(10.dp))
                            BetaBadge()
                        }
                    }
                },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.padding(start = 6.dp).size(44.dp).clip(CircleShape).background(s.primaryContainer)
                        ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад", tint = s.onPrimaryContainer) }
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = if (glassUi()) Color.Transparent else s.background,
                    scrolledContainerColor = if (glassUi()) Color.Black.copy(alpha = .35f) else s.background
                ),
                scrollBehavior = behavior
            )
        }
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
        ) {
            content()
            Spacer(Modifier.height(32.dp))
        }
    }
}

private fun pageTitle(p: String) = when (p) {
    "colors" -> "Цвета и тема"
    "glass" -> "Стиль и стекло"
    "dock" -> "Док"
    "drawer" -> "Меню приложений"
    "search" -> "Поиск"
    "fonts" -> "Шрифты"
    "icons" -> "Иконки"
    "home" -> "Главный экран"
    "profiles" -> "Копии и сброс"
    "anim" -> "Анимации"
    "lock" -> "Экран блокировки"
    "about" -> "О лаунчере"
    else -> "Настройки"
}

@Composable
fun SettingsScreen(a: SettingsActivity) {
    var page by rememberSaveable { mutableStateOf("main") }
    BackHandler(page != "main") { page = "main" }
    Surface(Modifier.fillMaxSize(), color = if (glassUi()) Color.Transparent else MaterialTheme.colorScheme.background) {
        if (glassUi()) GlassBackdrop(Modifier.fillMaxSize(), dim = .5f)
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val fwd = targetState != "main"
                val k = 100f / prefs.settingsAnimSpeed.coerceIn(50, 200)
                fun ms(v: Int) = if (prefs.animsEnabled) (v * k).toInt() else 0
                val ease = Motion.EmphasizedDecelerate
                val inFade = fadeIn(tween(ms(260), delayMillis = ms(60)))
                val outFade = fadeOut(tween(ms(160)))
                val enter = when (prefs.settingsAnim) {
                    "slide" -> slideInHorizontally(tween(ms(400), easing = ease)) { if (fwd) it else -it / 4 } + inFade
                    "fade" -> inFade
                    else -> scaleIn(tween(ms(420), easing = ease), initialScale = if (fwd) .82f else 1.10f) + inFade
                }
                val exit = when (prefs.settingsAnim) {
                    "slide" -> slideOutHorizontally(tween(ms(320), easing = ease)) { if (fwd) -it / 4 else it } + outFade
                    "fade" -> outFade
                    else -> scaleOut(tween(ms(260)), targetScale = if (fwd) 1.08f else .86f) + outFade
                }
                (enter togetherWith exit).using(SizeTransform(clip = false))
            },
            label = "page"
        ) { p ->
            PageScaffold(
                title = pageTitle(p),
                onBack = if (p != "main") ({ page = "main" }) else null,
                badge = p == "main"
            ) {
                when (p) {
                    "colors" -> ColorsPage()
                    "glass" -> GlassPage()
                    "dock" -> DockPage()
                    "drawer" -> DrawerPage()
                    "search" -> SearchPage()
                    "fonts" -> FontsPage()
                    "icons" -> IconsPage()
                    "home" -> HomeSettingsPage()
                    "profiles" -> { ProfilesPage(); ResetSection() }
                    "anim" -> AnimPage()
                    "lock" -> LockSettingsPage()
                    "about" -> AboutPage()
                    else -> MainPage(a) { page = it }
                }
            }
        }
    }
}

// ---------- страницы ----------

@Composable
fun AboutPage() {
    val s = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val version = remember {
        try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (e: Exception) { null }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Image(painterResource(R.drawable.lumi_art), "Lumi", Modifier.size(132.dp).clip(RoundedCornerShape(32.dp)))
        Spacer(Modifier.height(20.dp))
        Text("Lumi Launcher", style = MaterialTheme.typography.headlineMedium, color = s.onSurface, fontWeight = FontWeight.Bold)
        Text(version ?: "", style = MaterialTheme.typography.bodyLarge, color = s.primary)
    }
    var taps by remember { mutableStateOf(0) }
    var egg by remember { mutableStateOf(false) }
    if (egg) EggVideo { egg = false }
    SettingsGroup {
        item {
            Column(Modifier.fillMaxWidth().clickable { if (++taps >= 10) { taps = 0; egg = true } }) {
            Text("Владелец", style = MaterialTheme.typography.bodyMedium, color = s.onSurfaceVariant)
            Text("HyperTech", style = MaterialTheme.typography.titleLarge, color = s.primary, fontWeight = FontWeight.Bold)
            }
        }
        item {
            Text("Вдохновитель", style = MaterialTheme.typography.bodyMedium, color = s.onSurfaceVariant)
            Text("KyyrickTech", style = MaterialTheme.typography.titleLarge, color = s.onSurface, fontWeight = FontWeight.Bold)
        }
        item {
            Text("Это бета-версия, поэтому здесь могут быть баги", style = MaterialTheme.typography.bodyMedium, color = s.onSurface)
            Text("Основан на коде Material Launcher (лицензия MIT)", style = MaterialTheme.typography.bodySmall, color = s.onSurfaceVariant)
        }
    }
}

/** Фото кошки из пасхалки: на весь экран, закрывается крестиком или нажатием мимо картинки. */
@Composable
private fun CatDialog(onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClose() },
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.fillMaxWidth(.88f)) {
                Image(
                    painterResource(R.drawable.about_cat), contentDescription = "Кошка",
                    modifier = Modifier.fillMaxWidth().aspectRatio(736f / 1037f).clip(rc(28)),
                    contentScale = ContentScale.Crop
                )
                Box(
                    Modifier.align(Alignment.TopEnd).padding(12.dp).size(42.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = .55f)).clickable { onClose() },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.Close, contentDescription = "Закрыть", tint = Color.White) }
            }
        }
    }
}

@Composable
fun MainPage(a: SettingsActivity, go: (String) -> Unit) {
    val s = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { a.tick.intValue++ }
    val isDef = remember(a.tick.intValue) { isDefaultLauncher(a) }
    val version = remember {
        try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (e: Exception) { null }
    }

    var open by rememberSaveable { mutableStateOf("") }

    SettingsPreview()

    if (!isDef) {
        Spacer(Modifier.height(12.dp))
        Text(
            "Сделать Lumi основным", color = s.onPrimary, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().clip(CircleShape).background(s.primary)
                .clickable { defaultAction(a, isDef, launcher) }.padding(16.dp)
        )
    }

    // Четыре крупные карточки вместо длинного списка
    val cards = listOf("Вид" to Icons.Rounded.Create, "Значки" to Icons.Rounded.Star,
        "Рабочий стол" to Icons.Rounded.Home, "Ещё" to Icons.Rounded.Menu)
    cards.chunked(2).forEach { row ->
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { (name, icon) ->
                val on = open == name
                Column(
                    Modifier.weight(1f).height(108.dp).clip(rc(28))
                        .background(if (on) s.primary else s.surfaceContainerHigh)
                        .clickable { open = if (on) "" else name }.padding(18.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Icon(icon, null, tint = if (on) s.onPrimary else s.primary)
                    Text(name, fontWeight = FontWeight.Bold, color = if (on) s.onPrimary else s.onSurface)
                }
            }
        }
    }

    Column(Modifier.fillMaxWidth().animateContentSize(spring(dampingRatio = .8f, stiffness = 380f))) {
    if (open.isNotEmpty()) {
        Section(open)
        SettingsGroup {
            when (open) {
                "Вид" -> {
                    nav(Icons.Rounded.Create, null, "circle", 0, "Цвета и тема", "Режим, акцент, палитра") { go("colors") }
                    nav(null, "Aa", "circle", 1, "Шрифты", "Гарнитура и жирность") { go("fonts") }
                    nav(null, "◇", "circle", 2, "Стекло", "Material или Liquid Glass") { go("glass") }
                    nav(Icons.Rounded.PlayArrow, null, "circle", 0, "Анимации", "Запуск и разблокировка") { go("anim") }
                }
                "Значки" -> {
                    nav(Icons.Rounded.Star, null, "circle", 0, "Иконки", "Форма, цвет, размер, подписи") { go("icons") }
                }
                "Рабочий стол" -> {
                    nav(Icons.Rounded.Home, null, "circle", 0, "Главный экран", "Сетка, страницы") { go("home") }
                    nav(null, "Д", "circle", 1, "Док", "Размер, фон, скругление") { go("dock") }
                    nav(Icons.Rounded.Menu, null, "circle", 2, "Меню приложений", "Включение и колонки") { go("drawer") }
                    nav(Icons.Rounded.Search, null, "circle", 0, "Поиск", "Строка поиска") { go("search") }
                    nav(Icons.Rounded.Lock, null, "circle", 1, "Экран блокировки", "Часы и кнопки") { go("lock") }
                }
                else -> {
                    nav(null, "П", "circle", 0, "Копии и сброс", "Профили, экспорт, импорт") { go("profiles") }
                    action("Пройти заставку заново", "Приветствие и выбор приложений") {
                        prefs.welcomeDone = false
                        try { a.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
                    }
                    nav(null, "L", "circle", 1, "О лаунчере", "Версия, автор") { go("about") }
                }
            }
        }
    }
    }

    Text(
        "Lumi Launcher" + if (version != null) " · $version" else "",
        style = MaterialTheme.typography.bodySmall, color = s.onSurfaceVariant,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 28.dp)
    )
}

@Composable
fun GlassPage() {
    val ctx = LocalContext.current
    var glassRev by remember { mutableIntStateOf(0) }
    // образец стекла: по нему видно, что меняют ползунки
    if (glassUi() || prefs.folderGlass || prefs.dockGlass) {
        GlassPlate(
            rc(28), MaterialTheme.colorScheme.surfaceContainer, true, prefs.glassTransp, 0, "mono_black",
            Modifier.fillMaxWidth().height(140.dp), liquid = folderLiquid()
        ) {}
    }
    Section("Стиль интерфейса")
    SettingsGroup {
        block("Стиль") {
            ConnectedChoice(listOf("material" to "Material", "glass" to "Liquid Glass"), prefs.uiStyle) { prefs.uiStyle = it }
        }
        item {
            HintText(
                if (prefs.uiStyle == "glass") "Весь интерфейс в стекле: док, папки, поиск, меню приложений и всплывающие окна. Тема тёмная, плашек Material нет."
                else "Material: интерфейс по цветам темы. Стекло можно включить отдельно у дока и папок и миксовать со стилем Material."
            )
        }
    }
    if (glassUi() || prefs.folderGlass || prefs.dockGlass) {
        Section("Liquid Glass")
        SettingsGroup {
            slider("Прозрачность", "${prefs.glassTransp}%", prefs.glassTransp.toFloat(), 0f..100f) { prefs.glassTransp = it.toInt() }
            slider("Деформация краёв", "${prefs.glassBend}%", prefs.glassBend.toFloat(), 0f..100f) { prefs.glassBend = it.toInt() }
            slider("Размытие краёв", "${prefs.glassEdge}%", prefs.glassEdge.toFloat(), 0f..100f) { prefs.glassEdge = it.toInt() }
            toggle("Рефракция", prefs.glassRefractOn, "Радужные блики по краям, увеличение и жидкое искажение внутри") { prefs.glassRefractOn = it }
            if (prefs.glassRefractOn) slider("Сила рефракции", "${prefs.glassRefract}%", prefs.glassRefract.toFloat(), 0f..150f) { prefs.glassRefract = it.toInt() }
            if (WallSnap.hasSaved(ctx) || WallpaperStore.active(ctx)) {
                slider("Размытие в стекле", "${prefs.glassPicBlur}%", prefs.glassPicBlur.toFloat(), 0f..100f) {
                    if (it.toInt() != prefs.glassPicBlur) { prefs.glassPicBlur = it.toInt(); WallSnap.invalidate() }
                }
                slider("Затемнение в стекле", "${prefs.glassPicDim}%", prefs.glassPicDim.toFloat(), 0f..100f) {
                    if (it.toInt() != prefs.glassPicDim) { prefs.glassPicDim = it.toInt(); WallSnap.invalidate() }
                }
                if (WallSnap.hasSaved(ctx)) action("Сбросить картинку") { WallSnap.clearSaved(ctx); glassRev++ }
            }
        }
    }
}

/** Обои лаунчера: раздел в «Цвета и тема». */
@Composable
private fun WallpaperSection() {
    val ctx = LocalContext.current
    val app = ctx.applicationContext
    // в отдельном потоке: смена обоев может пересоздать экран (Material You)
    fun work(done: String, job: () -> Boolean) {
        Thread {
            val ok = try { job() } catch (_: Throwable) { false }
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                    Toast.makeText(app, if (ok) done else "Не удалось установить обои", Toast.LENGTH_SHORT).show()
            }
        }.start()
    }
    val wallPick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) work("Обои установлены") { WallpaperStore.applyUri(app, uri) }
    }
    var blur by remember { mutableStateOf(WallpaperStore.blur(ctx).toString()) }
    var dim by remember { mutableStateOf(WallpaperStore.dim(ctx).toString()) }
    var where by remember { mutableStateOf(WallpaperStore.where(ctx).toString()) }
    fun effect(key: String, v: String) {
        work("Сохранено. Без выбранных обоев лаунчера эффект не виден") { WallpaperStore.setEffect(app, key, v.toInt()); true }
    }
    Section("Обои")
    SettingsGroup {
        action("Выбрать обои лаунчера", "Стекло будет бликовать от них") { wallPick.launch("image/*") }
        action("Убрать обои лаунчера", "Снова будут видны системные или живые обои") { WallpaperStore.clear(app) }
        block("Размытие") {
            ConnectedChoice(listOf("0" to "Нет", "25" to "Слабое", "50" to "Среднее", "90" to "Сильное"), blur) { blur = it; effect("blur", it) }
        }
        block("Затемнение") {
            ConnectedChoice(listOf("0" to "Нет", "20" to "Слабое", "40" to "Среднее", "60" to "Сильное"), dim) { dim = it; effect("dim", it) }
        }
        block("Где размывать и затемнять") {
            ConnectedChoice(listOf("1" to "Главный", "2" to "Блокировка", "3" to "Везде"), where) { where = it; effect("where", it) }
        }
    }
}

@Composable
fun ColorsPage() {
    WallpaperSection()
    ThemePreview()
    Section("Тема")
    SettingsGroup {
        block("Режим") {
            ConnectedChoice(listOf("system" to "Системная", "light" to "Светлая", "dark" to "Тёмная"), prefs.themeMode) { prefs.themeMode = it }
        }
        block("Акцентный цвет") {
            var pickAccent by remember { mutableStateOf(false) }
            ColorDots(prefs.accent, "system", "Material You", onCustom = { pickAccent = true }) { prefs.accent = it }
            if (pickAccent) ColorPickerDialog(
                initial = parseCustomColor(prefs.accent) ?: 0xFF8B3DFF.toInt(),
                onDismiss = { pickAccent = false },
                onPick = { prefs.accent = customColorString(it); pickAccent = false }
            )
        }
    }
    Section("Палитра")
    SettingsGroup {
        block("Стиль палитры") {
            WrapChips(
                listOf(
                    "tonal" to "Тональный", "fidelity" to "Точный", "vibrant" to "Яркий",
                    "expressive" to "Выразительный", "rainbow" to "Радужный", "fruit" to "Фруктовый",
                    "neutral" to "Нейтральный", "mono" to "Монохромный"
                ), prefs.palette
            ) { prefs.palette = it }
        }
        slider("Контраст", "${prefs.contrast}%", prefs.contrast.toFloat(), 0f..100f) { prefs.contrast = it.toInt() }
    }
    Section("Формы")
    SettingsGroup {
        slider("Скругление углов", "${prefs.corner}%", prefs.corner.toFloat(), 0f..100f) { prefs.corner = it.toInt() }
    }
}

@Composable
fun FontsPage() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var custom by remember { mutableStateOf(CustomFonts.list()) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val name = withContext(Dispatchers.IO) { try { CustomFonts.import(uri) } catch (e: Throwable) { null } }
                if (name == null) {
                    Toast.makeText(ctx, "Не удалось открыть шрифт. Нужен файл TTF или OTF", Toast.LENGTH_LONG).show()
                } else {
                    custom = CustomFonts.list()
                    prefs.font = CustomFonts.PREFIX + name
                }
            }
        }
    }
    FontPreview()
    Section("Гарнитура")
    SettingsGroup {
        block("Шрифт приложения") {
            WrapChips(
                listOf("rounded" to "Скруглённый", "system" to "Системный", "serif" to "С засечками", "mono" to "Моно") +
                    SysFonts.list.map { it.first to it.second } +
                    custom.map { (CustomFonts.PREFIX + it) to CustomFonts.label(it) },
                prefs.font
            ) { prefs.font = it }
        }
        action("Импортировать шрифт", "Файл TTF или OTF") { picker.launch(arrayOf("*/*")) }
        if (prefs.font.startsWith(CustomFonts.PREFIX)) {
            action("Удалить выбранный шрифт", danger = true) {
                CustomFonts.delete(prefs.font.removePrefix(CustomFonts.PREFIX))
                prefs.font = "rounded"
                custom = CustomFonts.list()
            }
        }
    }
    Section("Жирность")
    SettingsGroup {
        block("Насыщенность текста") {
            ConnectedChoice(listOf("0" to "Обычная", "100" to "Средняя", "200" to "Жирная"), "${prefs.weightBoost}") { prefs.weightBoost = it.toInt() }
        }
    }
}

@Composable
fun IconsPage() {
    val ctx = LocalContext.current
    val packs = remember { IconPacks.list(ctx) }
    var drawShape by remember { mutableStateOf(false) }
    if (drawShape) ShapeDrawDialog { drawShape = false }
    var pickColor by remember { mutableStateOf(false) }
    var pickDuo by remember { mutableStateOf(0) }   // 1 — цвет плашки, 2 — цвет значка
    if (pickDuo != 0) {
        val cur = parseCustomColor(if (pickDuo == 1) prefs.duoPlate else prefs.duoGlyph) ?: 0xFF808080.toInt()
        ColorPickerDialog(initial = cur, onDismiss = { pickDuo = 0 }) { argb ->
            if (pickDuo == 1) prefs.duoPlate = customColorString(argb) else prefs.duoGlyph = customColorString(argb)
            pickDuo = 0
        }
    }
    if (pickColor) {
        ColorPickerDialog(
            initial = parseCustomColor(prefs.iconColor) ?: 0xFF6750A4.toInt(),
            onDismiss = { pickColor = false }
        ) { argb ->
            prefs.iconColor = customColorString(argb)
            prefs.iconMode = "themed"   // перекрас работает только в тематическом режиме
            pickColor = false
        }
    }
    SettingsPreview()
    Section("Внешний вид")
    SettingsGroup {
        block("Вид иконок") {
            ConnectedChoice(listOf("original" to "Оригинальные", "themed" to "Тематические · beta"), prefs.iconMode) { prefs.iconMode = it }
        }
        block(
            "Набор иконок",
            if (packs.isEmpty()) "Наборы иконок (Nova, ADW, Apex) на телефоне не найдены. Установите набор из Google Play, и он появится здесь."
            else "Приложения, которых нет в наборе, остаются с обычными иконками."
        ) {
            WrapChips(listOf("" to "Системные") + packs.map { it.pkg to it.label }, prefs.iconPack) { prefs.iconPack = it }
        }
    }
    Section("Форма и цвет")
    SettingsGroup {
        block("Форма иконок") {
            ShapeChips(prefs.iconShape) {
                // «Своя»: пока ничего не нарисовано, сразу открываем окно рисования
                if (it == "custom" && prefs.customShape.isEmpty()) drawShape = true else prefs.iconShape = it
            }
        }
        if (prefs.iconShape == "square") {
            slider("Скругление углов квадрата", "${prefs.squareCorner}%", prefs.squareCorner.toFloat(), 0f..50f) {
                prefs.squareCorner = it.toInt()
            }
        }
        action(
            "Нарисовать свою форму",
            if (prefs.customShape.isEmpty()) "Обведите контур пальцем" else "Перерисовать текущую форму"
        ) { drawShape = true }
        block("Цвет тематических иконок") {
            ColorDots(prefs.iconColor, "auto", "Как акцент", mono = true, onCustom = { pickColor = true }) {
                prefs.iconColor = it
                if (it.startsWith("mono_")) prefs.iconMode = "themed"   // перекрас работает только в тематическом режиме
            }
        }
    }
    Section("Двухцветная палитра")
    SettingsGroup {
        block(
            "Плашка и значок двух цветов",
            "Как на референсе: у части иконок яркая плашка и тёмный значок, у остальных наоборот. Работает вместо «Цвета тематических иконок». Для отдельного приложения цвета меняются местами в окне «Иконка и название»."
        ) {
            ConnectedChoice(listOf("off" to "Выкл", "same" to "Обычная", "mix" to "Вперемешку"), prefs.duoMode) {
                prefs.duoMode = it
                if (it != "off") prefs.iconMode = "themed"
            }
            if (prefs.duoMode != "off") {
                val sc = MaterialTheme.colorScheme
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf(1 to "Плашка", 2 to "Значок").forEach { (n, label) ->
                        val c = Color(parseCustomColor(if (n == 1) prefs.duoPlate else prefs.duoGlyph) ?: 0xFF808080.toInt())
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.size(52.dp).clip(CircleShape).background(c)
                                    .border(1.dp, sc.outlineVariant, CircleShape).clickable { pickDuo = n }
                            )
                            Text(label, fontSize = 12.sp, color = sc.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(
                        0xFF00E5CC to 0xFF003B36, 0xFFD0BCFF to 0xFF381E72, 0xFFFFB68A to 0xFF4A1F00,
                        0xFFFFB1C8 to 0xFF5C1130, 0xFFA8E6A1 to 0xFF0C3B10, 0xFF9ECAFF to 0xFF00325A,
                        0xFFFFE082 to 0xFF3E2E00, 0xFFF2F2F2 to 0xFF121212
                    ).forEach { (a, b) ->
                        Box(
                            Modifier.size(44.dp).clip(CircleShape).background(Color(a))
                                .border(1.dp, sc.outlineVariant, CircleShape)
                                .clickable { prefs.duoPlate = customColorString(a.toInt()); prefs.duoGlyph = customColorString(b.toInt()) },
                            contentAlignment = Alignment.Center
                        ) { Box(Modifier.size(18.dp).clip(CircleShape).background(Color(b))) }
                    }
                }
            }
        }
    }
    Section("Размер")
    SettingsGroup {
        slider("Размер иконок", "${prefs.iconSize} dp", prefs.iconSize.toFloat(), 40f..100f) { prefs.iconSize = it.toInt() }
        slider("В меню приложений", "${prefs.drawerIconSize} dp", prefs.drawerIconSize.toFloat(), 40f..100f) { prefs.drawerIconSize = it.toInt() }
        toggle("Подписи под иконками", prefs.showLabels) { prefs.showLabels = it }
    }
    if (prefs.simpleMode) CherryIconsSettings()
}

@Composable
fun AnimPage() {
    SettingsGroup {
        toggle("Анимации", prefs.animsEnabled, "Общий выключатель всех анимаций") { prefs.animsEnabled = it }
    }
    if (!prefs.animsEnabled) return
    Section("Переходы в настройках")
    SettingsGroup {
        block("Стиль") {
            ConnectedChoice(listOf("zoom" to "Приближение", "slide" to "Сдвиг", "fade" to "Плавно"), prefs.settingsAnim) { prefs.settingsAnim = it }
        }
        slider("Скорость переходов", "${prefs.settingsAnimSpeed}%", prefs.settingsAnimSpeed.toFloat(), 50f..200f) {
            prefs.settingsAnimSpeed = (it / 5f).toInt() * 5
        }
    }
    Section("Открытие и закрытие приложений")
    SettingsGroup {
        toggle("Анимация открытия и закрытия", prefs.openAnim) { prefs.openAnim = it }
        slider("Скорость анимации", "${prefs.animSpeed}%", prefs.animSpeed.toFloat(), 50f..200f) {
            prefs.animSpeed = (it / 5f).toInt() * 5
        }
        slider("Пауза перед открытием", "${prefs.openDelay} мс", prefs.openDelay.toFloat(), 0f..2000f) {
            prefs.openDelay = (it / 100f).toInt() * 100
        }
        toggle(
            "Углы окна как у экрана", prefs.animCornerAuto,
            "Скругление окна, в которое раскрывается иконка. Выключите, чтобы задать своё"
        ) { prefs.animCornerAuto = it }
        if (!prefs.animCornerAuto) {
            slider("Скругление углов окна", "${prefs.animCorner} dp", prefs.animCorner.toFloat(), 0f..64f) {
                prefs.animCorner = it.toInt()
            }
        }
        toggle(
            "Зум обоев при анимации", prefs.animWallZoom,
            if (Build.VERSION.SDK_INT >= 30) "Обои отъезжают вместе с открытием приложения. Работает не на всех прошивках"
            else "Нужен Android 11+"
        ) { prefs.animWallZoom = it }
        toggle(
            "Отдаление значков", prefs.animRecede,
            "Значки уходят вглубь под окном приложения и возвращаются при закрытии"
        ) { prefs.animRecede = it }
        toggle(
            "Размывать фон при анимации",
            prefs.animBlur,
            if (Build.VERSION.SDK_INT >= 31) "Не для слабых устройств" else "Не для слабых устройств · нужен Android 12+"
        ) { prefs.animBlur = it }
    }
    if (prefs.simpleMode) CherryAnimSettings()
    Section("Разблокировка")
    SettingsGroup {
        toggle("Анимация разблокировки", prefs.unlockAnim) { prefs.unlockAnim = it }
        if (prefs.unlockAnim) {
            block("Стиль") {
                ConnectedChoice(
                    listOf("pixel" to "Google Pixel", "normal" to "Обычная"),
                    if (prefs.unlockStyle == "normal") "normal" else "pixel"
                ) { prefs.unlockStyle = it }
            }
            action("Показать анимацию") { prefs.previewUnlock = true }
        }
    }
}

@Composable
fun HomeSettingsPage() {
    Section("Сетка")
    SettingsGroup {
        block("Колонок на главном экране") {
            ConnectedChoice(listOf(4, 5, 6, 7).map { "$it" to "$it" }, "${prefs.homeCols}") { prefs.homeCols = it.toInt() }
        }
        block("Рядов на главном экране") {
            WrapChips(listOf("0" to "Авто") + (4..10).map { "$it" to "$it" }, "${prefs.homeRows}") { prefs.homeRows = it.toInt() }
        }
        toggle(
            "Виджеты по сетке", prefs.widgetSnap,
            "Виджеты встают и растягиваются по клеткам. Выключено — любое место и размер"
        ) { prefs.widgetSnap = it }
    }
    Section("Листание страниц")
    SettingsGroup {
        block("Эффект", "Работает при перелистывании страниц рабочего стола") {
            WrapChips(PageEffects, prefs.pageEffect) { prefs.pageEffect = it }
        }
    }
    if (!glassUi()) {
        Section("Папки")
        SettingsGroup {
            toggle("Liquid Glass", prefs.folderGlass, "Выключите, и папки станут обычными плашками цвета темы. Настройки стекла общие, они в «Стиль и стекло»") { prefs.folderGlass = it }
        }
    }
}

@Composable
fun DockPage() {
    Section("Док")
    SettingsGroup {
        slider("Размер дока", "${prefs.dockSize} dp", prefs.dockSize.toFloat(), 36f..100f) { prefs.dockSize = it.toInt() }
        toggle("Фон дока", prefs.dockBg) { prefs.dockBg = it }
        if (prefs.dockBg) {
            slider("Ширина дока", "${prefs.dockWidth}%", prefs.dockWidth.toFloat(), 40f..100f) { prefs.dockWidth = it.toInt() }
            slider("Скругление углов", "${prefs.dockRadius} dp", prefs.dockRadius.toFloat(), 0f..60f) { prefs.dockRadius = it.toInt() }
            if (!glassUi()) {
                toggle("Liquid Glass", prefs.dockGlass, "Настройки стекла общие, они в «Стиль и стекло»") { prefs.dockGlass = it }
                if (!(prefs.dockGlass && Build.VERSION.SDK_INT >= 33)) {
                    slider("Затемнение дока", "${prefs.dockDim}%", prefs.dockDim.toFloat(), 0f..100f) { prefs.dockDim = it.toInt() }
                    slider("Размытие дока", "${prefs.dockBlur}%", prefs.dockBlur.toFloat(), 0f..100f) { prefs.dockBlur = it.toInt() }
                }
            }
        }
    }
}

@Composable
fun DrawerPage() {
    Section("Меню приложений")
    SettingsGroup {
        toggle(
            "Меню приложений", prefs.drawerEnabled,
            if (prefs.drawerEnabled) "Открывается свайпом вверх по рабочему столу"
            else "Выключено: классический вид, все приложения лежат на рабочем столе, свайп вверх ничего не открывает"
        ) { prefs.drawerEnabled = it }
        if (prefs.drawerEnabled) block("Колонок в списке приложений") {
            ConnectedChoice(listOf(4, 5, 6).map { "$it" to "$it" }, "${prefs.drawerCols}") { prefs.drawerCols = it.toInt() }
        }
    }
}

@Composable
fun SearchPage() {
    Section("Поиск")
    SettingsGroup {
        toggle("Виджет поиска Google под доком", prefs.showSearch) { prefs.showSearch = it }
        if (prefs.showSearch) {
            block("Вид строки поиска", "«Виджет Google» — настоящий виджет, «Своя» — строка лаунчера с полной настройкой фона") {
                ConnectedChoice(listOf("google" to "Виджет Google", "custom" to "Своя"), prefs.qsbStyle) { prefs.qsbStyle = it }
            }
            slider("Прозрачность", "${prefs.qsbTransp}%", prefs.qsbTransp.toFloat(), 0f..100f) { prefs.qsbTransp = it.toInt() }
            if (prefs.qsbStyle == "custom") {
                block("Стиль фона") {
                    ConnectedChoice(listOf("solid" to "Обычный", "glass" to "Liquid Glass"), prefs.qsbPlate) {
                        if (it != prefs.qsbPlate) {
                            prefs.qsbPlate = it
                            prefs.qsbTransp = if (it == "glass") 55 else 0
                        }
                    }
                }
                if (prefs.qsbTransp > 0) {
                    slider("Размытие фона", "${prefs.qsbBlur}%", prefs.qsbBlur.toFloat(), 0f..100f) { prefs.qsbBlur = it.toInt() }
                }
                block("Цвет строки") {
                    ColorDots(prefs.qsbColor, "auto", "Как тема", mono = true) { prefs.qsbColor = it }
                }
                val qh = if (prefs.qsbColor.startsWith("hue:")) prefs.qsbColor.removePrefix("hue:").toFloatOrNull() ?: 0f else 0f
                slider("Свой оттенок", if (prefs.qsbColor.startsWith("hue:")) "${qh.toInt()}°" else "нет", qh, 0f..360f) {
                    prefs.qsbColor = "hue:${it.toInt()}"
                }
            }
            item {
                HintText(
                    if (prefs.qsbStyle == "custom")
                        "Своя строка открывает поиск Google по нажатию. Размытие рисуется по копии обоев (Android 12+); если обои прочитать нельзя, будет просто прозрачная подкраска."
                    else
                        "Фон настоящего виджета Google рисует приложение Google, лаунчер не может менять его цвет и стекло. Здесь доступна только прозрачность всего виджета. Для цвета и Liquid Glass выберите «Своя».")
            }
        }
        action("Добавить виджет поиска заново", "Откройте главный экран после нажатия: лаунчер запросит разрешение на виджет") {
            prefs.qsbAsked = false; prefs.qsbId = -1
        }
    }
}

@Composable
fun ResetSection() {
    val ctx = LocalContext.current
    Section("Сброс и восстановление")
    SettingsGroup {
        action("Сбросить док", "Вернуть иконки дока к исходным", danger = true) { prefs.dock = ""; prefs.dockInit = false }
        action("Очистить главный экран", "Убрать все иконки с рабочего стола", danger = true) {
            prefs.homeCleared = true; prefs.home = ""; prefs.homeItems = ""; prefs.homeMigrated = true
        }
        action(
            "Восстановить расположение иконок",
            "Лаунчер сам хранит копии раскладки (главный экран, папки, док). Если иконки когда-нибудь пропадут, вернётся самая полная копия."
        ) {
            val ok = LayoutBackup.restoreBest()
            Toast.makeText(ctx, if (ok) "Расположение иконок восстановлено из копии" else "Копий раскладки пока нет", Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
fun ProfilesPage() {
    val ctx = LocalContext.current
    var ver by remember { mutableIntStateOf(0) }
    val names = remember(ver) { Profiles.names(ctx) }
    val active = remember(ver) { Profiles.active(ctx) }
    var nameDlg by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var applyName by remember { mutableStateOf<String?>(null) }
    var importJson by remember { mutableStateOf<org.json.JSONObject?>(null) }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val ok = runCatching {
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(SettingsIO.snapshot(ctx).toString(2).toByteArray()) } != null
            }.getOrDefault(false)
            Toast.makeText(ctx, if (ok) "Настройки сохранены в файл" else "Не удалось сохранить файл", Toast.LENGTH_SHORT).show()
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val j = runCatching {
                ctx.contentResolver.openInputStream(uri)?.use { org.json.JSONObject(it.readBytes().toString(Charsets.UTF_8)) }
            }.getOrNull()
            if (j != null && SettingsIO.isValid(j)) importJson = j
            else Toast.makeText(ctx, "Это не файл настроек Lumi Launcher", Toast.LENGTH_LONG).show()
        }
    }

    Section("Профили")
    SettingsGroup {
        action("Сохранить текущие настройки как профиль", "Цвета, иконки, раскладка, док, экран блокировки: всё сразу") {
            newName = ""; nameDlg = true
        }
        names.forEach { n ->
            item(onClick = { applyName = n }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            n + if (n == active) " · активен" else "", style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface
                        )
                        Text("Нажмите, чтобы применить", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { Profiles.delete(ctx, n); ver++ }) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        item {
            HintText(
                "При переключении профиля лаунчер перезапускается. Правки активного профиля сохраняются в него сами, " +
                    "поэтому можно спокойно переключаться туда и обратно.")
        }
    }
    Section("Копия настроек")
    SettingsGroup {
        action("Экспортировать настройки", "Файл .json со всеми настройками лаунчера") { export.launch("MaterialLauncher-settings.json") }
        action("Импортировать настройки", "Заменит текущие настройки настройками из файла") { import.launch(arrayOf("application/json", "text/*", "*/*")) }
        item {
            HintText("Виджеты, свои шрифты и картинка отпечатка в файл не входят: они привязаны к конкретному телефону.")
        }
    }

    if (nameDlg) AlertDialog(
        onDismissRequest = { nameDlg = false },
        title = { Text("Название профиля") },
        text = {
            Column {
                OutlinedTextField(newName, { newName = it.take(24) }, singleLine = true, label = { Text("Например, Работа") })
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("Работа", "Дом", "Ночь").forEach { TextButton(onClick = { newName = it }) { Text(it) } }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val n = newName.trim().replace(Regex("[:;|]"), " ")
                if (n.isNotEmpty()) { Profiles.save(ctx, n); ver++; nameDlg = false }
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = { nameDlg = false }) { Text("Отмена") } }
    )
    applyName?.let { n ->
        AlertDialog(
            onDismissRequest = { applyName = null },
            title = { Text("Применить профиль «$n»?") },
            text = { Text("Лаунчер перезапустится. Текущие настройки сохранятся в активный профиль, если он выбран.") },
            confirmButton = {
                TextButton(onClick = {
                    applyName = null
                    if (Profiles.apply(ctx, n)) SettingsIO.restart(ctx)
                    else Toast.makeText(ctx, "Не удалось применить профиль", Toast.LENGTH_SHORT).show()
                }) { Text("Применить") }
            },
            dismissButton = { TextButton(onClick = { applyName = null }) { Text("Отмена") } }
        )
    }
    importJson?.let { j ->
        AlertDialog(
            onDismissRequest = { importJson = null },
            title = { Text("Импортировать настройки?") },
            text = { Text("Текущие настройки будут заменены настройками из файла, лаунчер перезапустится. Если нужна возможность вернуться, сначала сохраните текущие как профиль.") },
            confirmButton = {
                TextButton(onClick = {
                    importJson = null
                    if (SettingsIO.apply(ctx, j, transfer = true)) SettingsIO.restart(ctx)
                    else Toast.makeText(ctx, "Не удалось применить настройки", Toast.LENGTH_SHORT).show()
                }) { Text("Импортировать") }
            },
            dismissButton = { TextButton(onClick = { importJson = null }) { Text("Отмена") } }
        )
    }
}

@Composable
fun LockSettingsPage() {
    val s = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val ok = saveFingerprintImage(ctx, uri)
            if (!ok) Toast.makeText(ctx, "Не удалось загрузить изображение", Toast.LENGTH_SHORT).show()
        }
    }
    var attempt by remember { mutableIntStateOf(0) }
    // слайдер в «скорости»: чем больше, тем быстрее; хранится время в мс (450 мс = 100%)
    val speed = (45000f / prefs.lockScanMs.coerceAtLeast(1) + 0.5f).toInt().coerceIn(25, 400)

    SettingsGroup {
        toggle(
            "Свой экран блокировки", prefs.lockEnabled,
            "Выключен по умолчанию. Если включить, анимация разблокировки играет только после отпечатка или свайпа вверх"
        ) { prefs.lockEnabled = it }
    }

    Section("Часы")
    SettingsGroup {
        item {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                LockPreview(Modifier.fillMaxWidth(.62f).aspectRatio(9f / 19.5f))
            }
            HintText("Тяните часы пальцем в любое место, щипком меняйте размер. Шрифт «Растяжимый» тянется по высоте, как на iOS 26: тяните белую полоску под часами вниз. Остальные шрифты не растягиваются.")
        }
        block("Стиль часов") {
            ConnectedChoice(listOf("stack" to "Столбиком (Pixel)", "line" to "В строку"), prefs.lockClockStyle) { prefs.lockClockStyle = it }
        }
        block("Шрифт часов") { ClockFontPicker() }
        if (prefs.lockClockStyle == "stack") {
            slider("Расстояние между цифрами", "${prefs.lockClockGap}%", prefs.lockClockGap.toFloat(), 30f..110f) { prefs.lockClockGap = it.toInt() }
        }
        toggle("Дата под часами", prefs.lockDate) { prefs.lockDate = it }
        slider("Размер часов", "${prefs.lockClockScale}%", prefs.lockClockScale.toFloat(), 30f..300f) { prefs.lockClockScale = it.toInt() }
        if (prefs.lockClockFont == "ios") {
            slider("Растяжение по высоте", "${prefs.lockClockStretch}%", prefs.lockClockStretch.toFloat(), 100f..300f) { prefs.lockClockStretch = it.toInt() }
        }
        action("Вернуть часы на место") { prefs.lockClockX = 500; prefs.lockClockY = 230; prefs.lockClockScale = 100; prefs.lockClockGap = 70; prefs.lockClockStretch = 100 }
    }

    Section("Виджеты и ярлыки")
    SettingsGroup {
        toggle("Заряд батареи", prefs.lockWBattery, "Под датой, двигается вместе с часами") { prefs.lockWBattery = it }
        toggle("Ближайший будильник", prefs.lockWAlarm, "Под датой, показывает время следующего будильника") { prefs.lockWAlarm = it }
        toggle("Фонарик", prefs.lockTorch, "Кнопка в левом нижнем углу") { prefs.lockTorch = it }
        toggle("Камера", prefs.lockCamera, "Кнопка в правом нижнем углу") { prefs.lockCamera = it }
        block("Вид кнопок фонарика и камеры") {
            ConnectedChoice(listOf("m" to "Material You", "g" to "Стеклянные"), if (prefs.lockBtnGlass) "g" else "m") { prefs.lockBtnGlass = it == "g" }
        }
        item { HintText("Это встроенные элементы лаунчера. Виджеты других приложений на экран блокировки пока не ставятся.") }
    }

    Section("Отпечаток пальца")
    SettingsGroup {
        item {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                LockPreview(Modifier.fillMaxWidth(.62f).aspectRatio(9f / 19.5f), target = "fp")
            }
            HintText("Тяните отпечаток пальцем в любое место экрана или точнее настройте ползунками.")
        }
        slider("Положение по горизонтали", "${prefs.lockFpX / 10}%", prefs.lockFpX.toFloat(), 0f..1000f) { prefs.lockFpX = it.toInt() }
        slider("Положение по вертикали", "${prefs.lockFpY / 10}%", prefs.lockFpY.toFloat(), 0f..1000f) { prefs.lockFpY = it.toInt() }
        action("Вернуть отпечаток на место") { prefs.lockFpX = 500; prefs.lockFpY = 880 }
        toggle(
            "Подпись над отпечатком", prefs.lockHint,
            "Надпись «Коснитесь датчика или проведите вверх». Выключите, чтобы её не было"
        ) { prefs.lockHint = it }
        slider("Скорость сканирования", "$speed%", speed.toFloat(), 25f..400f) {
            prefs.lockScanMs = (45000f / it.coerceAtLeast(25f)).toInt()
        }
        item {
            HintText(
                "Время «сканирования»: ${prefs.lockScanMs} мс. Отпечаток только нарисован, настоящий палец приложение не читает: прижмите и подержите значок, и откроется рабочий стол.")
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                key(attempt) { FingerprintButton(prefs.lockScanMs, true, 84.dp) { attempt++ } }
            }
        }
    }

    Section("Значок отпечатка")
    SettingsGroup {
        block(
            "Вид значка",
            if (prefs.lockFpImage.isNotEmpty()) "Сейчас стоит своя картинка. Нажмите на любой вид, чтобы заменить её." else null
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("pixel" to "Pixel", "rings" to "Кольца", "spiral" to "Завиток", "coloros" to "Color OS").forEach { (k, l) ->
                    val sel = prefs.lockFpStyle == k
                    Column(
                        Modifier.weight(1f).clip(rc(20))
                            .background(if (sel) s.primaryContainer else s.surfaceContainerHighest)
                            .clickable { prefs.lockFpStyle = k; prefs.lockFpImage = "" }
                            .padding(vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        FingerprintGlyph(if (sel) s.onPrimaryContainer else s.onSurface, Modifier.size(44.dp), k)
                        Spacer(Modifier.height(6.dp))
                        Text(l, fontSize = 12.sp, color = if (sel) s.onPrimaryContainer else s.onSurfaceVariant)
                    }
                }
            }
        }
        action("Выбрать свою картинку", "Изображение из галереи на значке отпечатка") { pick.launch("image/*") }
        if (prefs.lockFpImage.isNotEmpty()) {
            action("Убрать свою картинку", danger = true) { removeFingerprintImage(ctx) }
            block("Как вписать картинку") {
                ConnectedChoice(listOf("fill" to "Заполнить (обрезать)", "fit" to "Вписать целиком"), prefs.lockFpFit) { prefs.lockFpFit = it }
            }
        }
    }
}

/** Плитки со шрифтами для часов на экране блокировки: каждая показывает «12:45» своим шрифтом. */
@Composable
fun ClockFontPicker() {
    val s = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var custom by remember { mutableStateOf(CustomFonts.list()) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val name = withContext(Dispatchers.IO) { try { CustomFonts.import(uri) } catch (e: Throwable) { null } }
                if (name == null) {
                    Toast.makeText(ctx, "Не удалось открыть шрифт. Нужен файл TTF или OTF", Toast.LENGTH_LONG).show()
                } else {
                    custom = CustomFonts.list()
                    prefs.lockClockFont = CustomFonts.PREFIX + name   // только для часов, шрифт приложения не меняется
                }
            }
        }
    }
    val items = LockClockFonts.presets + custom.map { LockClockFonts.resolve(CustomFonts.PREFIX + it) }
    items.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { f ->
                val sel = f.id == prefs.lockClockFont
                Column(
                    Modifier.weight(1f).clip(rc(20))
                        .background(if (sel) s.primaryContainer else s.surfaceContainerHighest)
                        .clickable { prefs.lockClockFont = f.id }
                        .padding(vertical = 12.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val fg = if (sel) s.onPrimaryContainer else s.onSurface
                    ClockText(f, "12:45", 26.dp, if (f.family != null) FontWeight.Normal else FontWeight.Black, fg, false)
                    Text(
                        f.label, fontSize = 11.sp, maxLines = 1,
                        color = if (sel) s.onPrimaryContainer else s.onSurfaceVariant
                    )
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    TonalAction("Свой шрифт для часов (TTF, OTF)") { picker.launch(arrayOf("*/*")) }
}

/** Пасхалка: 10 нажатий на «Владелец». Видео играет со звуком и закрывается само. */
@Composable
private fun EggVideo(onClose: () -> Unit) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { c ->
                    android.widget.VideoView(c).apply {
                        setVideoURI(android.net.Uri.parse("android.resource://${c.packageName}/${R.raw.egg}"))
                        setOnCompletionListener { onClose() }
                        setOnErrorListener { _, _, _ -> onClose(); true }
                        start()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
