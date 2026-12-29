// Анимации и стек виджетов перенесены из HyperSpring (https://github.com/olilio3/HyperSpring, Apache-2.0)
// и переписаны на Compose для этого лаунчера.
package com.kyy.launcher

import android.os.Build
import android.view.animation.OvershootInterpolator
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import kotlin.math.*

fun springMod() = prefs.lspOn && prefs.modSpring
fun springOn() = springMod() && prefs.springAnim && prefs.animsEnabled

/** Единственное место, где включаются анимации: CherryPick Genie и HyperSpring вместе не работают. */
fun setSpringAnim(on: Boolean) { prefs.springAnim = on; if (on) prefs.animIos = false }
fun setGenieAnim(on: Boolean) { prefs.animIos = on; if (on) prefs.springAnim = false }

val HsOvershoot = Easing { OvershootInterpolator(2.2f).getInterpolation(it) }
val HsExpo = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

private fun smooth(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

/** Классический джинн: дальний от значка край идёт первым, ближний отстаёт, бока изгибаются. */
fun geniePath(r: Rect, sw: Float, sh: Float, p: Float, radius: Float, thickness: Float = 1f): Path {
    val t = p.coerceIn(0f, 1f)
    val down = r.center.y > sh / 2f
    val n = 96   // частые срезы, чтобы скруглённые концы были гладкими
    val left = ArrayList<Offset>(); val right = ArrayList<Offset>()
    val top = r.top * (1f - smooth(t * if (down) 1.35f else 1f))
    val bottom = r.bottom + (sh - r.bottom) * smooth(t * if (down) 1f else 1.35f)
    // толщина начала: полоска быстро расширяется от ширины значка до заданной и не выходит за экран
    val bw = minOf(r.width * (1f + (thickness - 1f) * smooth(t * 5f)), sw)
    val bl = (r.center.x - bw / 2f).coerceIn(0f, sw - bw)
    val br = bl + bw
    for (i in 0..n) {
        val v = (1f - cos(PI.toFloat() * i / n)) / 2f
        val far = if (down) v else 1f - v
        val q = smooth(t * 1.6f - far * 0.6f)
        val y = top + (bottom - top) * v
        val xl = bl * (1f - q)
        val xr = br + (sw - br) * q
        // скругляем верх и низ: у края сдвигаем бока внутрь по дуге
        val height = bottom - top
        val rad = minOf(radius, height / 2f, (xr - xl) / 2f).coerceAtLeast(0f)
        val d = minOf(v, 1f - v) * height
        val inset = if (d < rad) rad - sqrt(rad * rad - (rad - d) * (rad - d)) else 0f
        left += Offset(xl + inset, y)
        right += Offset(xr - inset, y)
    }
    return Path().apply {
        moveTo(left[0].x, left[0].y)
        right.forEach { lineTo(it.x, it.y) }
        left.asReversed().forEach { lineTo(it.x, it.y) }
        close()
    }
}

// ---------- расступание значков (по IconPush из HyperSpring) ----------
val LocalLaunches = staticCompositionLocalOf<List<Launch>> { emptyList() }

/** Сдвиг при силе 100% вплотную к значку и расстояние, на котором он слабеет в e раз (доли ширины экрана). */
private const val PUSH_REACH = 0.6f
private const val PUSH_FALLOFF = 0.63f

/** Место значка, запомненное в начале конкретного запуска. */
private class PushAnchor { var launch: Launch? = null; var rect = Rect.Zero }

/** Насколько значок с местом [center] сейчас отодвинут анимацией [l]. */
fun hsShift(center: Offset, l: Launch, sw: Float): Offset {
    val d = center - l.rect.center
    val dist = d.getDistance()
    if (dist < 1f) return Offset.Zero
    val push = smooth(l.p.value) * PUSH_REACH * (prefs.hsPushStrength / 100f) * sw * exp(-dist / (PUSH_FALLOFF * sw))
    return d / dist * push
}

/** Значок или виджет отъезжает от того, из которого открывается приложение, и возвращается при закрытии. */
@Composable
fun Modifier.hsPush(): Modifier {
    val launches = LocalLaunches.current
    val sw = LocalContext.current.resources.displayMetrics.widthPixels.toFloat()
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val anchor = remember { PushAnchor() }
    return onGloballyPositioned { bounds = it.boundsInWindow() }.graphicsLayer {
        if (!springOn() || !prefs.hsPush || bounds.isEmpty) return@graphicsLayer
        // из меню приложений и из папки расступаться не от чего
        val l = launches.filter { !it.fromDrawer && !it.fromFolder }.maxByOrNull { it.p.value } ?: return@graphicsLayer
        // Пока идёт анимация, рабочий стол уменьшен («отодвигается»), и повторный замер даёт смещённое место: тогда
        // нажатый значок принимался за соседний и дёргался. Поэтому место берём один раз, в начале запуска.
        if (anchor.launch !== l) { anchor.launch = l; anchor.rect = bounds }
        val home = anchor.rect
        if (home.contains(l.rect.center)) return@graphicsLayer   // сам нажатый значок стоит на месте
        val shift = hsShift(home.center, l, sw)
        translationX = shift.x
        translationY = shift.y
    }
}

// ---------- стек виджетов: "главный:второй,третий;..." ----------
fun stacks(): Map<Int, List<Int>> = prefs.stacks.split(";").mapNotNull { e ->
    val host = e.substringBefore(':').toIntOrNull() ?: return@mapNotNull null
    host to e.substringAfter(':').split(",").mapNotNull { it.toIntOrNull() }
}.toMap()

private fun saveStacks(m: Map<Int, List<Int>>) {
    prefs.stacks = m.entries.filter { it.value.isNotEmpty() }.joinToString(";") { "${it.key}:${it.value.joinToString(",")}" }
}

/** Какой виджет стека сейчас показан (по id первого): переживает перенос виджета и смену страницы. */
val stackShown = mutableStateMapOf<Int, Int>()

/** Положить виджет other в стек виджета host (свой стек он приносит с собой). */
fun MainActivity.stackOnto(host: Int, other: Int) {
    val m = stacks().toMutableMap()
    m[host] = m[host].orEmpty() + other + m.remove(other).orEmpty()
    saveStacks(m)
    stackShown[host] = other
    stackShown.remove(other)
    widgets.remove(other); rects.remove(other); widgetPage.remove(other)
    prefs.widgets = widgets.joinToString(",")
    saveWidgetPages(); saveRects()
}

/** Убрать из стека один виджет (не первый). */
fun MainActivity.removeFromStack(host: Int, wid: Int) {
    val m = stacks().toMutableMap()
    m[host] = m[host].orEmpty() - wid
    saveStacks(m)
    stackShown.remove(host)
    if (wid >= 0) this.host.deleteAppWidgetId(wid) else ClockCfg.remove(wid)
}

/** Разобрать стек: виджеты возвращаются на ту же страницу. */
fun MainActivity.unstack(id: Int) {
    val m = stacks().toMutableMap()
    val members = m.remove(id) ?: return
    saveStacks(m)
    val base = rects[id] ?: return
    members.forEachIndexed { i, w ->
        val k = 24f * (i + 1)
        widgets.add(w); widgetPage[w] = widgetPage[id] ?: 0
        rects[w] = WRect(base.x + k, base.y + k, base.w, base.h)
    }
    prefs.widgets = widgets.joinToString(",")
    saveWidgetPages(); saveRects()
}

/** Стек: виден только один виджет и точки; вертикальный свайп листает пружиной. */
@Composable
fun WidgetStackView(ids: List<Int>, card: @Composable (Int) -> Unit) {
    val cur = ids.indexOf(stackShown[ids.first()]).coerceAtLeast(0)
    var dy by remember(ids) { mutableFloatStateOf(0f) }
    var reveal by remember(ids) { mutableFloatStateOf(0f) }
    var fade by remember(ids) { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val dens = LocalContext.current.resources.displayMetrics.density
    Box(
        Modifier.fillMaxSize().pointerInput(ids) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (dy != 0f) return@awaitEachGesture
                val vt = VelocityTracker()
                var drag = false
                var total = 0f
                val radius = 72f * dens
                while (true) {
                    val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    if (!c.pressed) break
                    vt.addPosition(c.uptimeMillis, c.position)
                    val d = c.position - down.position
                    if (!drag && abs(d.y) > viewConfiguration.touchSlop && abs(d.y) > abs(d.x)) drag = true
                    if (drag) {
                        c.consume()   // виджет и жест меню приложений это касание больше не получают
                        total = d.y
                        dy = sign(total) * radius * ln(1f + abs(total) / radius) * 0.9f
                        reveal = 0.35f * (abs(total) / size.height).coerceAtMost(1f)
                    }
                }
                if (!drag) return@awaitEachGesture
                
                val vy = vt.calculateVelocity().y
                val commit = abs(total) >= 0.22f * size.height || (abs(vy) > 600f * dens && vy * total > 0f)
                val from = dy
                val r0 = reveal
                val end = if (commit) sign(total) * 0.5f * size.height else 0f
                if (commit) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                scope.launch {
                    animate(0f, 1f, animationSpec = spring(if (commit) 0.92f else 0.86f, if (commit) 224f else 247f, 0.002f)) { q, _ ->
                        dy = from + (end - from) * q
                        reveal = r0 + ((if (commit) 1f else 0f) - r0) * q
                        fade = if (commit) (q / 0.8f).coerceIn(0f, 1f) else 0f
                    }
                    if (commit) stackShown[ids.first()] = ids[(ids.indexOf(stackShown[ids.first()]).coerceAtLeast(0) + 1) % ids.size]
                    dy = 0f; reveal = 0f; fade = 0f
                }
            }
        }
    ) {
        // порядок виджетов в дереве не меняется (только zIndex), чтобы они не пересоздавались при листании
        ids.forEachIndexed { i, wid ->
            val level = (i - cur + ids.size) % ids.size
            key(wid) {
                Box(Modifier.fillMaxSize().zIndex(-level.toFloat()).graphicsLayer {
                    if (level == 0) {
                        translationY = dy
                        val s = 1f - 0.08f * fade
                        scaleX = s; scaleY = s
                        alpha = 1f - fade
                        val b = 12f * dens * fade
                        if (Build.VERSION.SDK_INT >= 31 && b > 1f) renderEffect = BlurEffect(b, b, TileMode.Decal)
                    } else {
                        // в покое следующий виджет скрыт и проявляется только во время свайпа
                        alpha = if (level == 1) reveal.coerceIn(0f, 1f) else 0f
                        val s = 0.94f + 0.06f * reveal
                        scaleX = s; scaleY = s
                    }
                }) { card(wid) }
            }
        }
        Column(
            Modifier.align(Alignment.CenterEnd).padding(end = 4.dp).zIndex(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            repeat(ids.size) { i ->
                Box(
                    Modifier.size(6.dp)
                        .background(Color.White.copy(alpha = if (i == cur) 1f else 0.4f), CircleShape)
                        .border(0.5.dp, Color.Black.copy(alpha = 0.25f), CircleShape)
                )
            }
        }
    }
}
