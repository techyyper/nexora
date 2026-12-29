package com.kyy.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Check
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.star
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin

private val Greetings = listOf(
    "Привет", "Hello", "Hola", "Bonjour", "Hallo", "Ciao", "Olá", "こんにちは", "안녕하세요", "你好",
    "مرحبا", "Merhaba", "Hej", "नमस्ते", "Γεια σου", "Cześć", "שלום", "Xin chào", "สวัสดี", "Привіт",
    "Salam", "Ahoj", "Sawubona", "Halo"
)

private fun blobShapes(): List<RoundedPolygon> = listOf(
    RoundedPolygon.star(10, 1f, 0.87f, CornerRounding(0.55f)),
    RoundedPolygon.star(4, 1f, 0.6f, CornerRounding(0.5f)),
    RoundedPolygon(6, rounding = CornerRounding(0.25f)),
    RoundedPolygon.star(8, 1f, 0.72f, CornerRounding(0.4f)),
    RoundedPolygon(5, rounding = CornerRounding(0.3f)),
    RoundedPolygon.star(12, 1f, 0.9f, CornerRounding(0.6f)),
    RoundedPolygon.star(6, 1f, 0.65f, CornerRounding(0.5f)),
    RoundedPolygon(3, rounding = CornerRounding(0.4f)),
    RoundedPolygon.star(5, 1f, 0.55f, CornerRounding(0.45f)),
    RoundedPolygon.star(7, 1f, 0.8f, CornerRounding(0.5f))
)

/** Фигура плавно перетекает в следующую, а цвет — в следующий цвет. [shift] разводит фазы двух фигур. */
private fun DrawScope.drawBlob(
    morphs: List<Morph>, colors: List<Color>, t: Float, shift: Int,
    center: Offset, radius: Float, rotation: Float
) {
    val st = t / 4.5f + shift
    val i = floor(st).toInt()
    val f = st - i
    val e = f * f * (3f - 2f * f)
    val morph = morphs[i % morphs.size]
    val color = lerpColor(colors[i % colors.size], colors[(i + 1) % colors.size], e)
    val path = Path()
    var first = true
    for (c in morph.asCubics(e)) {
        if (first) {
            path.moveTo(center.x + c.anchor0X * radius, center.y + c.anchor0Y * radius)
            first = false
        }
        path.cubicTo(
            center.x + c.control0X * radius, center.y + c.control0Y * radius,
            center.x + c.control1X * radius, center.y + c.control1Y * radius,
            center.x + c.anchor1X * radius, center.y + c.anchor1Y * radius
        )
    }
    path.close()
    withTransform({ rotate(rotation, center) }) { drawPath(path, color) }
}

/** Шаг 1: плывущие фигуры, меняющие цвет, и «привет» на разных языках. */
@Composable
private fun GreetingStep(onDone: () -> Unit) {
    val sc = MaterialTheme.colorScheme
    val blobColors = listOf(sc.primaryContainer, sc.tertiaryContainer, sc.secondaryContainer)
    val shapes = remember { blobShapes() }
    val morphs = remember { shapes.indices.map { Morph(shapes[it], shapes[(it + 1) % shapes.size]) } }

    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { n ->
                if (last != 0L) time += (n - last) / 1_000_000_000f
                last = n
            }
        }
    }
    val idx by remember { derivedStateOf { (time / 3.2f).toInt() % Greetings.size } }

    Box(
        Modifier.fillMaxSize().background(sc.surface)
            .pointerInput(Unit) { detectTapGestures { } }   // не пропускаем касания на рабочий стол под приветствием
    ) {
        // Фигуры целиком помещаются в экран: центр всегда отступает от краёв на радиус плюс запас на дрейф
        Canvas(Modifier.fillMaxSize()) {
            val t = time
            val w = size.width
            val h = size.height
            fun cx(frac: Float, r: Float, drift: Float): Float =
                (w * frac + w * drift).coerceIn(r + w * 0.02f, w - r - w * 0.02f)
            val r1 = w * 0.17f
            val r2 = w * 0.36f
            val r3 = w * 0.10f
            drawBlob(
                morphs, blobColors, t, 0,
                Offset(cx(0.70f, r1, 0.04f * sin(t * 0.35f)), h * (0.13f + 0.015f * cos(t * 0.5f))),
                r1, t * 6f
            )
            drawBlob(
                morphs, blobColors, t, 3,
                Offset(cx(0.50f, r2, 0.03f * cos(t * 0.3f)), h * (0.68f + 0.015f * sin(t * 0.4f))),
                r2, -t * 4f
            )
            drawBlob(
                morphs, blobColors, t, 6,
                Offset(cx(0.20f, r3, 0.03f * sin(t * 0.45f)), h * (0.30f + 0.015f * cos(t * 0.35f))),
                r3, t * 9f
            )
        }

        // название сверху
        Row(
            Modifier.align(Alignment.TopCenter).systemBarsPadding().padding(top = 24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Lumi Launcher", color = sc.onSurface, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(10.dp))
            Text(
                "beta", color = sc.onSecondaryContainer, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(CircleShape).background(sc.secondaryContainer)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }

        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(top = 96.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Фиксированная область: слова разных письменностей не двигают друг друга и не прыгают по высоте
            Crossfade(
                targetState = idx,
                modifier = Modifier.fillMaxWidth().height(100.dp),
                animationSpec = tween(900),
                label = "hello"
            ) { i ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        Greetings[i], color = sc.onSurface, fontSize = 64.sp, lineHeight = 72.sp,
                        fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 1
                    )
                }
            }
        }

        Text(
            "Привет! Это бета-версия, поэтому здесь могут быть баги",
            color = sc.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.BottomCenter).systemBarsPadding()
                .padding(start = 32.dp, end = 32.dp, bottom = 112.dp)
        )

        // Невидимый прогрев: все надписи раскладываются заранее, чтобы системные шрифты
        // для китайского, арабского и др. не подгружались прямо во время анимации
        Column(Modifier.requiredSize(1.dp).graphicsLayer { alpha = 0f }) {
            Greetings.forEach { Text(it, fontSize = 64.sp, lineHeight = 72.sp, maxLines = 1) }
        }

        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().systemBarsPadding().padding(bottom = 28.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.fillMaxWidth(0.72f).height(60.dp).clip(CircleShape).background(sc.primary)
                    .clickable { onDone() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, "Далее", Modifier.size(28.dp), tint = sc.onPrimary)
            }
        }
    }
}

/**
 * Экран первого запуска по шагам: приветствие, выбор до 4 приложений для главного экрана, подсказка,
 * как добавлять приложения самому, вопрос про LSPosed.
 * Тем, кто ответил «да», дальше показывается, где включить модуль.
 * В классическом виде второй и третий шаги пропускаются. По окончании отдаёт выбранные приложения.
 */
@Composable
fun WelcomeScreen(apps: List<AppInfo>, onDone: (List<String>, Boolean) -> Unit) {
    val sc = MaterialTheme.colorScheme
    var step by remember { mutableIntStateOf(0) }
    var picked by remember { mutableStateOf(emptyList<String>()) }
    // классический вид: все приложения и так лежат на рабочем столе, выбирать и объяснять нечего
    val classic = !prefs.drawerEnabled
    BackHandler(step > 0) { step = if (classic && step == 3) 0 else step - 1 }
    Box(
        Modifier.fillMaxSize().background(sc.surface)
            .pointerInput(Unit) { detectTapGestures { } }   // касания не доходят до рабочего стола под приветствием
    ) {
        Crossfade(targetState = step, animationSpec = tween(400), label = "welcomeStep") { st ->
            when (st) {
                0 -> GreetingStep { step = if (classic) 3 else 1 }
                1 -> PickAppsStep(
                    apps, picked,
                    onToggle = { pkg ->
                        picked = if (pkg in picked) picked - pkg else if (picked.size < 4) picked + pkg else picked
                    },
                    onNext = { step = 2 }
                )
                2 -> HowToStep { step = 3 }
                3 -> ModeStep { custom -> if (custom) step = 4 else onDone(picked, false) }
                else -> LsposedStep { onDone(picked, true) }
            }
        }
    }
}

@Composable
private fun PillButton(text: String, onClick: () -> Unit) {
    val sc = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxWidth().padding(vertical = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            Modifier.fillMaxWidth(0.72f).height(60.dp).clip(CircleShape).background(sc.primary).clickable { onClick() },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text, color = sc.onPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(10.dp))
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(24.dp), tint = sc.onPrimary)
        }
    }
}

/** Шаг 2: выбрать до 4 приложений, которые сразу окажутся на главном экране. */
@Composable
private fun PickAppsStep(apps: List<AppInfo>, picked: List<String>, onToggle: (String) -> Unit, onNext: () -> Unit) {
    val sc = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(24.dp))
        Text("Выберите 4 приложения", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = sc.onSurface)
        Spacer(Modifier.height(8.dp))
        Text(
            "Они сразу появятся на главном экране, чтобы он не был пустым. Остальные можно добавить потом.",
            style = MaterialTheme.typography.bodyMedium, color = sc.onSurfaceVariant
        )
        Spacer(Modifier.height(14.dp))
        Text(
            "Выбрано ${picked.size} из 4",
            color = if (picked.size == 4) sc.onPrimary else sc.onSecondaryContainer,
            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(CircleShape)
                .background(if (picked.size == 4) sc.primary else sc.secondaryContainer)
                .padding(horizontal = 14.dp, vertical = 6.dp)
        )
        val list = remember(apps) { apps.distinctBy { it.pkg } }
        LazyVerticalGrid(
            GridCells.Fixed(4), Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(top = 16.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(list, key = { it.pkg }) { app ->
                val on = app.pkg in picked
                Column(
                    Modifier.clip(RoundedCornerShape(16.dp)).clickable { onToggle(app.pkg) }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box {
                        Box(
                            Modifier.then(if (on) Modifier.border(2.5.dp, sc.primary, RoundedCornerShape(20.dp)) else Modifier)
                                .padding(4.dp)
                        ) { AppIcon(app, 52.dp) }
                        if (on) Box(
                            Modifier.align(Alignment.TopEnd).offset(2.dp, (-2).dp).size(22.dp).clip(CircleShape).background(sc.primary),
                            contentAlignment = Alignment.Center
                        ) { Icon(Icons.Rounded.Check, null, Modifier.size(14.dp), tint = sc.onPrimary) }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        app.label, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = sc.onSurface, textAlign = TextAlign.Center
                    )
                }
            }
        }
        PillButton(if (picked.isEmpty()) "Пропустить" else "Далее", onNext)
    }
}

private fun wSeg(t: Float, a: Float, b: Float): Float {
    val x = ((t - a) / (b - a)).coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

private fun wMix(a: Float, b: Float, t: Float) = a + (b - a) * t

/**
 * Шаг 3: как добавить приложение на главный экран. Зацикленная анимация на макете телефона:
 * свайп вверх, долгое нажатие на приложение, пункт «На главный экран», значок появляется на рабочем столе.
 */
@Composable
private fun HowToStep(onDone: () -> Unit) {
    val sc = MaterialTheme.colorScheme
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) withFrameNanos { n ->
            if (last != 0L) time = (time + (n - last) / 1_000_000_000f) % 10.8f
            last = n
        }
    }
    val t = time
    val sheet = wSeg(t, 0.8f, 2.4f) * (1f - wSeg(t, 6.2f, 7.0f))
    val press = wSeg(t, 3.0f, 4.4f)
    val popup = wSeg(t, 4.4f, 4.7f) * (1f - wSeg(t, 5.8f, 6.1f))
    val rowHot = wSeg(t, 5.3f, 5.5f) * (1f - wSeg(t, 5.9f, 6.1f))
    val newIcon = wSeg(t, 7.2f, 7.8f) * (1f - wSeg(t, 10.0f, 10.6f))
    val active = when { t < 3.0f -> 0; t < 4.6f -> 1; else -> 2 }

    // палец: снизу вверх, к значку, к пункту меню
    val p1 = wSeg(t, 0.8f, 2.4f); val p2 = wSeg(t, 2.4f, 3.0f); val p3 = wSeg(t, 4.6f, 5.4f)
    var fx = 100f; var fy = 332f
    fy = wMix(fy, 170f, p1)
    fx = wMix(fx, 79f, p2); fy = wMix(fy, 113f, p2)
    fx = wMix(fx, 106f, p3); fy = wMix(fy, 188f, p3)
    val fAlpha = wSeg(t, 0.4f, 0.8f) * (1f - wSeg(t, 6.3f, 6.8f))
    val tapScale = 1f - 0.25f * (wSeg(t, 5.4f, 5.55f) * (1f - wSeg(t, 5.55f, 5.75f)))
    val ring = if (t in 3.0f..4.6f) press else 0f

    val iconColors = listOf(sc.primaryContainer, sc.secondaryContainer, sc.tertiaryContainer)
    val phone = RoundedCornerShape(28.dp)

    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp)) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(24.dp))
            Text(
                "Как добавить приложение на главный экран", style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold, color = sc.onSurface, textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(20.dp))

            // макет телефона
            Box(Modifier.size(200.dp, 340.dp).clip(phone).background(sc.surfaceContainerHigh).border(2.dp, sc.outlineVariant, phone)) {
                // главный экран: пара значков, место под новый и док
                listOf(20f, 74f).forEachIndexed { i, x ->
                    Box(Modifier.offset(x.dp, 48.dp).size(40.dp).clip(RoundedCornerShape(12.dp)).background(iconColors[i + 1].copy(alpha = .7f)))
                }
                Box(
                    Modifier.offset(128.dp, 48.dp).size(40.dp)
                        .graphicsLayer {
                            val k = 0.6f + 0.4f * newIcon + 0.14f * sin(newIcon * PI.toFloat())
                            scaleX = k; scaleY = k; alpha = newIcon
                        }
                        .clip(RoundedCornerShape(12.dp)).background(sc.primary),
                    contentAlignment = Alignment.Center
                ) { Box(Modifier.size(14.dp).clip(CircleShape).background(sc.onPrimary.copy(alpha = .85f))) }
                Box(Modifier.offset(12.dp, 284.dp).size(176.dp, 44.dp).clip(RoundedCornerShape(16.dp)).background(sc.surfaceContainerHighest))
                for (i in 0..3) Box(
                    Modifier.offset((22 + i * 42).dp, 292.dp).size(28.dp).clip(RoundedCornerShape(9.dp))
                        .background(iconColors[i % 3].copy(alpha = .8f))
                )

                // меню приложений выезжает снизу
                Box(
                    Modifier.offset(y = (340f * (1f - sheet)).dp).size(200.dp, 340.dp)
                        .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(sc.surface)
                ) {
                    Box(Modifier.offset(80.dp, 10.dp).size(40.dp, 4.dp).clip(CircleShape).background(sc.outlineVariant))
                    for (r in 0..3) for (c in 0..3) {
                        val target = r == 1 && c == 1
                        val k = if (target) 1f + 0.14f * press * (1f - wSeg(t, 4.5f, 4.7f)) else 1f
                        Box(
                            Modifier.offset((16 + c * 46).dp, (44 + r * 52).dp).size(34.dp)
                                .graphicsLayer { scaleX = k; scaleY = k }
                                .clip(RoundedCornerShape(11.dp))
                                .background(if (target) sc.primary else iconColors[(r + c) % 3].copy(alpha = .85f))
                        )
                    }
                }

                // меню приложения, появляется после долгого нажатия
                if (popup > 0f) Column(
                    Modifier.offset(48.dp, 134.dp).width(112.dp)
                        .graphicsLayer {
                            alpha = popup; scaleX = 0.9f + 0.1f * popup; scaleY = 0.9f + 0.1f * popup
                            transformOrigin = TransformOrigin(0f, 0f)
                        }
                        .clip(RoundedCornerShape(12.dp)).background(sc.surfaceContainerHighest).padding(vertical = 4.dp)
                ) {
                    listOf("О приложении", "В док", "На главный экран", "Своя иконка").forEachIndexed { i, label ->
                        Box(
                            Modifier.fillMaxWidth().height(20.dp)
                                .background(if (i == 2) sc.primaryContainer.copy(alpha = rowHot) else Color.Transparent)
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                label, fontSize = 9.5.sp, maxLines = 1,
                                fontWeight = if (i == 2) FontWeight.Bold else FontWeight.Normal,
                                color = if (i == 2) sc.primary else sc.onSurface
                            )
                        }
                    }
                }

                // «палец»: кольцо при удержании и сам кружок
                if (ring > 0f && ring < 1f) Box(
                    Modifier.offset((fx - 14f - 20f * ring).dp, (fy - 14f - 20f * ring).dp).size((28f + 40f * ring).dp)
                        .clip(CircleShape).border(2.dp, sc.primary.copy(alpha = .7f * (1f - ring)), CircleShape)
                )
                Box(
                    Modifier.offset((fx - 14f).dp, (fy - 14f).dp).size(28.dp)
                        .graphicsLayer { alpha = fAlpha; scaleX = tapScale * (1f - 0.12f * press); scaleY = tapScale * (1f - 0.12f * press) }
                        .clip(CircleShape).background(sc.onSurface.copy(alpha = .28f))
                        .border(2.dp, sc.onSurface.copy(alpha = .5f), CircleShape)
                )
            }

            Spacer(Modifier.height(22.dp))
            listOf(
                "Смахните вверх по главному экрану, откроется меню приложений",
                "Зажмите нужное приложение, появится его меню",
                "Нажмите «На главный экран», значок окажется на рабочем столе"
            ).forEachIndexed { i, text ->
                val on = i == active
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(28.dp).clip(CircleShape).background(if (on) sc.primary else sc.surfaceContainerHighest),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("${i + 1}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (on) sc.onPrimary else sc.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(
                        text, style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (on) sc.onSurface else sc.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        PillButton("Далее", onDone)
    }
}

/** После ответа «да»: где включить Liquid Glass значки и анимацию. Макет сверху и подсветка в списке идут по кругу. */
@Composable
private fun LsposedStep(onDone: () -> Unit) {
    val sc = MaterialTheme.colorScheme
    val steps = listOf(
        "Откройте значок LSPosed на главном экране",
        "Включите модуль CherryPick Icons",
        "Нажмите на него и настройте жидкие иконки и анимацию"
    )
    var active by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2200)
            active = (active + 1) % steps.size
        }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp)) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(24.dp))
            Text(
                "Liquid Glass значки и анимации", style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold, color = sc.onSurface, textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "LSPosed включится сам, root не нужен.",
                style = MaterialTheme.typography.bodyMedium, color = sc.onSurfaceVariant, textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(18.dp))

            // макет того, что нажимать на текущем шаге
            Box(
                Modifier.fillMaxWidth().height(112.dp).clip(RoundedCornerShape(28.dp)).background(sc.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                Crossfade(targetState = active, animationSpec = tween(350), label = "lspMock") { i ->
                    Box(Modifier.fillMaxSize().padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
                        when (i) {
                            0 -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(52.dp).clip(CircleShape).background(sc.primary))
                                Spacer(Modifier.height(6.dp))
                                Text("LSPosed", fontSize = 12.sp, color = sc.onSurface)
                            }
                            1 -> MockRow("CherryPick Icons", true)
                            else -> MockRow("CherryPick Icons", null, "Нажмите, чтобы настроить")
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))

            steps.forEachIndexed { i, text ->
                val on = i == active
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(28.dp).clip(CircleShape).background(if (on) sc.primary else sc.surfaceContainerHighest),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("${i + 1}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (on) sc.onPrimary else sc.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(
                        text, style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (on) sc.onSurface else sc.onSurfaceVariant
                    )
                }
            }
            if (android.os.Build.VERSION.SDK_INT < 33) {
                Spacer(Modifier.height(8.dp))
                Text("Для жидких иконок нужен Android 13 или новее", style = MaterialTheme.typography.bodySmall, color = sc.error)
            }
            Spacer(Modifier.height(8.dp))
        }
        PillButton("Понятно", onDone)
    }
}

/** Строка настроек в макете; [switchOn] = null, если переключателя нет. */
@Composable
private fun MockRow(title: String, switchOn: Boolean?, hint: String? = null) {
    val sc = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(sc.surface).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = sc.onSurface)
            if (hint != null) Text(hint, style = MaterialTheme.typography.labelMedium, color = sc.primary)
        }
        if (switchOn != null) Switch(switchOn, null)
    }
}

/** Вопрос про LSPosed: [onNext] получает true, если нужна полная кастомизация. */
@Composable
private fun ModeStep(onNext: (Boolean) -> Unit) {
    val sc = MaterialTheme.colorScheme
    var custom by remember { mutableStateOf<Boolean?>(null) }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp)) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(24.dp))
            Text(
                "Знаете ли вы, что такое LSPosed?", style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold, color = sc.onSurface, textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(20.dp))
            ModeCard(false, custom == false, "Нет, хочу просто лаунчер", "Liquid Glass иконки и Genie сразу в настройках") { custom = false }
            Spacer(Modifier.height(14.dp))
            ModeCard(true, custom == true, "Да, хочу больше кастома", "Root не нужен, это лишь отдельные настройки") { custom = true }
            Spacer(Modifier.height(12.dp))
            Text("Потом LSPosed можно включить в настройках.", style = MaterialTheme.typography.bodySmall, color = sc.onSurfaceVariant)
        }
        val choice = custom
        if (choice != null) PillButton("Далее") { onNext(choice) }
    }
}

@Composable
private fun ModeCard(lsp: Boolean, on: Boolean, title: String, text: String, onClick: () -> Unit) {
    val sc = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(sc.surfaceContainerHigh)
            .border(if (on) 3.dp else 1.dp, if (on) sc.primary else sc.outlineVariant, shape)
            .clickable { onClick() }.padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ModePicture(lsp)
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = sc.onSurface, textAlign = TextAlign.Center)
        Text(text, style = MaterialTheme.typography.bodySmall, color = sc.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

/** Картинка: обычный рабочий стол или «стеклянный» с модулями LSPosed. */
@Composable
private fun ModePicture(lsp: Boolean) {
    val sc = MaterialTheme.colorScheme
    val colors = listOf(sc.primary, sc.secondary, sc.tertiary)
    Canvas(Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(18.dp))) {
        drawRect(if (lsp) sc.primaryContainer else sc.surface)
        if (lsp) {
            drawCircle(sc.tertiary, size.height * 0.55f, Offset(size.width * 0.2f, size.height * 0.2f))
            drawCircle(sc.primary, size.height * 0.45f, Offset(size.width * 0.8f, size.height * 0.85f))
        }
        val s = 36.dp.toPx()
        val gap = (size.width - 4 * s) / 5
        val r = androidx.compose.ui.geometry.CornerRadius(12.dp.toPx())
        for (row in 0..1) for (c in 0..3) {
            val p = Offset(gap + c * (s + gap), 13.dp.toPx() + row * (s + 12.dp.toPx()))
            val box = androidx.compose.ui.geometry.Size(s, s)
            if (lsp) {
                drawRoundRect(Color.White.copy(alpha = .35f), p, box, r)
                drawRoundRect(Color.White.copy(alpha = .9f), p, box, r, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                drawCircle(Color.White, s * 0.18f, p + Offset(s / 2, s / 2))
            } else drawRoundRect(colors[(row + c) % 3], p, box, r)
        }
    }
}
