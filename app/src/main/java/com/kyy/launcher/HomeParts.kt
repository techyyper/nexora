package com.kyy.launcher

import android.appwidget.AppWidgetHostView
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

/** Положение и размер виджета на главном экране, в dp. */
class WRect(val x: Float, val y: Float, val w: Float, val h: Float)

private const val MIN_W = 56f

/** Содержимое виджета: системный виджет, часы или стек. Используется и на странице, и под пальцем при переносе. */
@Composable
fun WidgetContent(a: MainActivity, id: Int, w: Float, h: Float) {
    val stacked = if (springMod()) stacks()[id].orEmpty() else emptyList()
    val one: @Composable (Int) -> Unit = { wid ->
        val wi = if (wid >= 0) a.wm.getAppWidgetInfo(wid) else null
        if (wi != null) AndroidView(
            factory = { c -> a.host.createView(c, wid, wi) as AppWidgetHostView },
            update = { v ->
                @Suppress("DEPRECATION")
                v.updateAppWidgetSize(null, w.toInt(), h.toInt(), w.toInt(), h.toInt())
            },
            modifier = Modifier.fillMaxSize()
        ) else if (wid < 0) ClockFace(ClockCfg.shape(wid), ClockCfg.style(wid), Modifier.fillMaxSize())
    }
    if (stacked.isNotEmpty()) WidgetStackView(listOf(id) + stacked, one) else one(id)
}

/** Выбор вида часов. host — виджет, чей размер подгоняется (у стека это его первый виджет). */
@Composable
fun ClockDialog(a: MainActivity, id: Int, host: Int, mw: Float, mh: Float, onClose: () -> Unit) {
    ClockStyleDialog(
        ClockCfg.shape(id), ClockCfg.style(id),
        { ClockCfg.setShape(id, it) },
        { st ->
            ClockCfg.setStyle(id, st)
            // «Строка» вытянута в ширину, остальные виды квадратные: подгоняем размер виджета
            a.rects[host]?.let { c ->
                if (st == "line") {
                    if (ClockCfg.shape(id) == "circle") ClockCfg.setShape(id, "rounded")
                    val w = minOf(maxOf(c.w, 240f), mw)
                    a.rects[host] = WRect(c.x.coerceAtMost(maxOf(0f, mw - w)), c.y, w, 110f)
                } else if (c.h < 150f || c.w < 150f) {
                    a.rects[host] = WRect(c.x.coerceAtMost(maxOf(0f, mw - 180f)), c.y.coerceAtMost(maxOf(0f, mh - 180f)), 180f, 180f)
                }
                a.saveRects()
            }
        },
        onClose
    )
}

@Composable
fun PlacedWidget(a: MainActivity, id: Int, r: WRect, maxW: Float, maxH: Float, held: Boolean) {
    val s = MaterialTheme.colorScheme
    val dens = LocalDensity.current.density
    // id < 0 — встроенный виджет (часы), у него нет системного провайдера
    val info = if (id >= 0) (a.wm.getAppWidgetInfo(id) ?: return) else null
    val editing = a.editWidget.intValue == id
    val mw by rememberUpdatedState(maxW)
    val mh by rememberUpdatedState(maxH)

    // режим «по сетке»: вне редактирования показываем выровненным, после жеста сохраняем выровненным
    val snap = {
        if (prefs.widgetSnap) a.rects[id]?.let { a.rects[id] = HomeMetrics.snapped(it, a.widgetPage[id] ?: 0) }
    }
    val save = { snap(); a.saveRects() }
    LaunchedEffect(editing) { if (editing) snap() }
    val shown = if (prefs.widgetSnap && !editing) HomeMetrics.snapped(r, a.widgetPage[id] ?: 0) else r

    val move: (Float, Float) -> Unit = { dx, dy ->
        a.rects[id]?.let { c ->
            a.rects[id] = WRect(
                (c.x + dx).coerceIn(0f, maxOf(0f, mw - c.w)),
                (c.y + dy).coerceIn(0f, maxOf(0f, mh - c.h)), c.w, c.h
            )
        }
    }
    // l/t — сдвиг левого/верхнего края, rr/b — правого/нижнего (dp)
    val resize: (Float, Float, Float, Float) -> Unit = { l, t, rr, b ->
        a.rects[id]?.let { c ->
            var x0 = c.x + l; var y0 = c.y + t
            var x1 = c.x + c.w + rr; var y1 = c.y + c.h + b
            if (l != 0f) x0 = x0.coerceIn(0f, maxOf(0f, x1 - MIN_W)) else x1 = x1.coerceIn(x0 + MIN_W, maxOf(x0 + MIN_W, mw))
            if (t != 0f) y0 = y0.coerceIn(0f, maxOf(0f, y1 - MIN_W)) else y1 = y1.coerceIn(y0 + MIN_W, maxOf(y0 + MIN_W, mh))
            a.rects[id] = WRect(x0, y0, x1 - x0, y1 - y0)
        }
    }

    Box(
        Modifier
            .offset { IntOffset((shown.x * dens).roundToInt(), (shown.y * dens).roundToInt()) }
            .size(shown.w.dp, shown.h.dp)
            .hsPush()
            // перенос и меню по долгому нажатию обрабатывает главный экран (HomePage): виджет может уехать на другую страницу
            .graphicsLayer { val k = if (held) 1.05f else 1f; scaleX = k; scaleY = k }
    ) {
        WidgetContent(a, id, shown.w, shown.h)
        if (editing) {
            val shape = rc(14)
            Box(
                Modifier.fillMaxSize()
                    .background(s.primary.copy(alpha = .14f), shape)
                    .border(2.dp, s.primary, shape)
                    .pointerInput(id) {
                        detectDragGestures(onDragEnd = { save() }) { change, drag ->
                            change.consume()
                            move(drag.x / dens, drag.y / dens)
                        }
                    },
            )
            ResizeHandle(Modifier.align(Alignment.TopStart), dens, { save() }) { dx, dy -> resize(dx, dy, 0f, 0f) }
            ResizeHandle(Modifier.align(Alignment.TopEnd), dens, { save() }) { dx, dy -> resize(0f, dy, dx, 0f) }
            ResizeHandle(Modifier.align(Alignment.BottomStart), dens, { save() }) { dx, dy -> resize(dx, 0f, 0f, dy) }
            ResizeHandle(Modifier.align(Alignment.BottomEnd), dens, { save() }) { dx, dy -> resize(0f, 0f, dx, dy) }
        }
    }
}

@Composable
private fun ResizeHandle(modifier: Modifier, dens: Float, onEnd: () -> Unit, onDrag: (Float, Float) -> Unit) {
    val s = MaterialTheme.colorScheme
    Box(
        modifier.size(40.dp).pointerInput(Unit) {
            detectDragGestures(onDragEnd = onEnd) { change, drag ->
                change.consume()
                onDrag(drag.x / dens, drag.y / dens)
            }
        },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(20.dp).clip(CircleShape).background(s.primary).border(2.dp, Color.White, CircleShape))
    }
}

@Composable
fun HostedWidget(
    a: MainActivity, id: Int, modifier: Modifier = Modifier,
    minHeight: Dp = 48.dp
) {
    val info = a.wm.getAppWidgetInfo(id) ?: return
    BoxWithConstraints(modifier) {
        val dens = LocalDensity.current
        // высота = заявленная виджетом (минимум по ячейкам), но не меньше запаса, чтобы содержимое не обрезалось
        val h = maxOf(with(dens) { maxOf(info.minHeight, info.minResizeHeight).toDp() }, minHeight)
        val w = maxWidth
        AndroidView(
            factory = { c -> a.host.createView(c, id, info) as AppWidgetHostView },
            update = { v ->
                @Suppress("DEPRECATION")
                v.updateAppWidgetSize(null, w.value.toInt(), h.value.toInt(), w.value.toInt(), h.value.toInt())
            },
            modifier = Modifier.fillMaxWidth().height(h)
        )
    }
}

/**
 * Строка поиска под доком. Стиль «Google» — настоящий виджет Google (его внутренний фон рисует само приложение Google,
 * поэтому у него регулируется только прозрачность всего виджета). Стиль «Свой» — строка, которую рисует лаунчер:
 * прозрачность, размытие, цвет и Liquid Glass, как у папок.
 */
@Composable
fun QsbWidget(a: MainActivity) {
    val id = a.qsb.intValue
    val custom = prefs.qsbStyle == "custom" || glassUi()
    if (!custom && id != -1 && a.wm.getAppWidgetInfo(id) != null) {
        val alpha = 1f - prefs.qsbTransp.coerceIn(0, 100) / 100f
        key(id) {
            HostedWidget(
                a, id,
                Modifier.fillMaxWidth().padding(horizontal = 12.dp).graphicsLayer { this.alpha = alpha },
                minHeight = 72.dp
            )
        }
    } else {
        val s = MaterialTheme.colorScheme
        val gu = glassUi()
        val glass = gu || prefs.qsbPlate == "glass"
        val transp = if (gu) prefs.glassTransp else prefs.qsbTransp
        val colorKey = if (gu) "mono_black" else prefs.qsbColor
        val on = if (gu) Color.White else plateOn(glass, prefs.qsbTransp, prefs.qsbColor, s.surfaceContainerHigh, s.onSurfaceVariant)
        GlassPlate(
            rc(28), s.surfaceContainerHigh, glass, transp, prefs.qsbBlur, colorKey,
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth().height(56.dp).clickable { a.openSearch() },
            Alignment.CenterStart,
            if (glass) folderLiquid() else null
        ) {
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, null, tint = on)
                Spacer(Modifier.width(14.dp))
                Text("Поиск в Google", color = on, fontSize = 16.sp)
            }
        }
    }
}
