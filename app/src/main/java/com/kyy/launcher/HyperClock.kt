package com.kyy.launcher

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.*

// Узкий гротеск как в HyperOS: цифры строятся по месту, поэтому при растяжении толщина штриха не плывёт.
private fun Path.poly(vararg v: Float) {
    moveTo(v[0], v[1])
    for (i in 2 until v.size step 2) lineTo(v[i], v[i + 1])
    close()
}

/** Цифра [ch] шириной [w] с левым краем [x]: в [fill] — заливаемые части, в [line] — штрихи толщиной [t]. */
private fun digit(ch: Char, x: Float, w: Float, h: Float, t: Float, round: Float, fill: Path, lines: MutableList<Path>, solid: MutableList<Path>) {
    val l = x + t / 2; val r = x + w - t / 2; val e = x + w
    val top = t / 2; val bot = h - t / 2; val mid = (l + r) / 2
    val rx = (r - l) / 2 * round; val ry = rx * 1.15f
    val k = .45f
    fun move(a: Float, b: Float) { lines.add(Path().apply { moveTo(a, b) }) }
    fun to(a: Float, b: Float) = lines.last().lineTo(a, b)
    // скруглённый угол: из текущей точки через угол (cx, cy) в (a, b)
    fun turn(fx: Float, fy: Float, cx: Float, cy: Float, a: Float, b: Float) =
        lines.last().cubicTo(fx + (cx - fx) * (1 - k), fy + (cy - fy) * (1 - k), a + (cx - a) * (1 - k), b + (cy - b) * (1 - k), a, b)
    fun oval(a: Float, up: Float, c: Float, down: Float) {
        val qx = min(rx, (c - a) / 2); val qy = min(ry, (down - up) / 2)
        move(a, up + qy); turn(a, up + qy, a, up, a + qx, up); to(c - qx, up); turn(c - qx, up, c, up, c, up + qy)
        to(c, down - qy); turn(c, down - qy, c, down, c - qx, down); to(a + qx, down); turn(a + qx, down, a, down, a, down - qy)
        lines.last().close()
    }
    // нижний крюк: вниз по правой стороне и обратно вверх по левой до endY
    fun hookDown(endY: Float) {
        to(r, bot - ry); turn(r, bot - ry, r, bot, r - rx, bot); to(l + rx, bot); turn(l + rx, bot, l, bot, l, bot - ry); to(l, endY)
    }
    fun arch(fromY: Float, up: Float) {
        move(l, fromY); to(l, up + ry); turn(l, up + ry, l, up, l + rx, up); to(r - rx, up); turn(r - rx, up, r, up, r, up + ry)
    }
    // жирные «0», «8», «9» — сплошные контуры с прорезями, пропорции сняты с фото
    if (ch == '0' || ch == '8' || ch == '9') {
        val c = w * .41f * round; val inset = w * .21f
        val p = Path()
        fun hole(a: Float, b: Float) {
            val cr = CornerRadius((w - 2 * t) / 2 * round)
            p.addRoundRect(RoundRect(x + t, a, e - t, b, cr, cr, cr, cr))
        }
        // угол: ведём от (ax, ay) через вершину (cx, cy) в (bx, by)
        fun corner(ax: Float, ay: Float, cx: Float, cy: Float, bx: Float, by: Float) {
            p.lineTo(ax, ay)
            p.cubicTo(ax + (cx - ax) * .58f, ay + (cy - ay) * .58f, bx + (cx - bx) * .58f, by + (cy - by) * .58f, bx, by)
        }
        p.moveTo(x, c)
        corner(x, c, x, 0f, x + c, 0f)
        corner(e - c, 0f, e, 0f, e, c)
        when (ch) {
            '0' -> {
                corner(e, h - c, e, h, e - c, h); corner(x + c, h, x, h, x, h - c)
                hole(inset, h - inset)
            }
            '9' -> {
                // k: 0 — тонкая девятка, 1 — жирная; между ними форма меняется плавно
                val k = ((t / w - .3f) / .1f).coerceIn(0f, 1f)
                fun mix(u: Float, v: Float) = u + (v - u) * k
                val bowl = h * mix(.55f, .65f)
                val yb = mix(h * .52f, h - c)
                val xr = mix(x + w * .1f + t * 1.1f, e - c)
                p.lineTo(e, yb)
                p.cubicTo(e, yb + (h - yb) * .58f * k, xr + (e - xr) * .58f * k, h, xr, h)
                p.lineTo(mix(x + w * .1f, x + w * .29f), h)
                p.lineTo(x + w * .56f, bowl)
                p.cubicTo(x + w * .2f, bowl, x, bowl - c * .4f, x, bowl - c)
                hole(inset.coerceAtMost(t), bowl - min(t, h * .11f))
            }
            else -> {
                val m = h * .485f; val d = w * .3f
                p.lineTo(e, m - d); p.cubicTo(e, m - d * .4f, e - w * .1f, m - d * .1f, e - w * .235f, m)
                p.cubicTo(e - w * .1f, m + d * .1f, e, m + d * .4f, e, m + d)
                corner(e, h - c, e, h, e - c, h); corner(x + c, h, x, h, x, h - c)
                p.lineTo(x, m + d); p.cubicTo(x, m + d * .4f, x + w * .1f, m + d * .1f, x + w * .235f, m)
                p.cubicTo(x + w * .1f, m - d * .1f, x, m - d * .4f, x, m - d)
                hole(inset, h * .42f); hole(h * .55f, h - inset)
            }
        }
        p.close()
        solid.add(p)
        return
    }
    when (ch) {
        '0' -> oval(l, top, r, bot)
        '1' -> fill.poly(e - t, 0f, e, 0f, e, h, e - t, h, e - t, h * .056f, x, h * .092f, x, h * .058f)
        '2' -> {
            arch(h * .22f, top); to(r, h * .3f); lines.last().cubicTo(r, h * .45f, l, h * .68f, l, h * .84f)
            to(l, bot); to(e, bot)
        }
        '3' -> {
            move(x, top); to(r, top); to(l, h * .45f)
            val q = min(ry, h * .05f)
            // скруглённый конец под плечом — отдельной «капсулой», чтобы угол не срезался
            solid.add(Path().apply {
                val cr = CornerRadius(t / 2 * ((round - .3f) / .7f))
                addRoundRect(RoundRect(x, h * .41f, x + t, h * .5f, cr, cr, cr, cr))
            })
            move(l, h * .46f); to(l, h * .4f + q); turn(l, h * .4f + q, l, h * .4f, mid, h * .4f); turn(mid, h * .4f, r, h * .4f, r, h * .4f + ry)
            hookDown(h * .66f)
        }
        '4' -> {
            fill.poly(e - t * 1.9f, 0f, e - t * .75f, 0f, x + t, h * .68f, e, h * .68f, e, h * .68f + t * .85f, x, h * .68f + t * .85f, x, h * .66f)
            fill.poly(e - t * 1.6f, h * .42f, e - t * .6f, h * .3f, e - t * .6f, h, e - t * 1.6f, h)
        }
        '5' -> {
            move(e, top); to(l, top); to(l, h * .5f)
            move(l, h * .5f); turn(l, h * .5f, l, h * .39f, mid, h * .39f); turn(mid, h * .39f, r, h * .39f, r, h * .39f + ry)
            hookDown(h * .65f)
        }
        '6' -> { move(r - w * .1f, t * .15f); to(l, h * .5f); to(l, h * .64f); oval(l, h * .45f, r, bot) }
        '7' -> fill.poly(x, 0f, e, 0f, e, t * .85f, x + w * .12f + t, h, x + w * .12f, h, e - t * 1.05f, t * .85f, x, t * .85f)
        '8' -> { oval(l + w * .03f, top, r - w * .03f, h * .47f); oval(l, h * .47f, r, bot) }
        '9' -> { oval(l, top, r, h * .55f); move(r, h * .36f); to(r, h * .5f); to(l + w * .1f, h - t * .15f) }
    }
}

/** Часы в стиле HyperOS: высокие цифры любого размера; за дугу в правом нижнем углу растягиваются. */
@Composable
fun HyperClock(unit: Dp, edit: Boolean) {
    val ctx = LocalContext.current
    val now by produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); delay(60_000L - value % 60_000L + 30L) }
    }
    val time = SimpleDateFormat(if (android.text.format.DateFormat.is24HourFormat(ctx)) "HHmm" else "hhmm", Locale.US).format(Date(now))
    val date = SimpleDateFormat("d MMM, EE", Locale.getDefault()).format(Date(now)).replace(".", "")
        .split(" ").joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
    val k = prefs.lockClockScale / 100f
    val w = unit * (prefs.hyW * k)
    val h = unit * (prefs.hyH * k)
    val d = LocalDensity.current
    val unitPx = with(d) { unit.toPx() }.coerceAtLeast(.1f)
    val frost = prefs.hyFrost / 100f
    val resume = (ctx as? MainActivity)?.resume?.intValue ?: 0
    val wall = remember(resume, WallSnap.revision) { WallSnap.get(ctx, resume) }
    var pos by remember { mutableStateOf(Offset.Zero) }
    val alpha = prefs.xmAlpha / 100f
    val tint = if (prefs.hyColored) (XmColors[prefs.hyColor] ?: XmColors.getValue("sunset")).second else null

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (prefs.lockDate) Text(date, color = Color.White, fontSize = with(d) { (unit * 18f).toSp() })
        Spacer(Modifier.height(unit * 8f))
        Box(Modifier.requiredSize(w, h)) {
            val base = Modifier.fillMaxSize().onGloballyPositioned { pos = it.positionInWindow() }
            val glass = prefs.hyGlass && wall != null && Build.VERSION.SDK_INT >= 33
            val look = if (prefs.hyGlass && wall != null && Build.VERSION.SDK_INT >= 33) base.hyperGlass(wall, { pos }, frost, alpha, tint)
            else base.graphicsLayer { this.alpha = alpha * (.35f + .5f * frost); compositingStrategy = CompositingStrategy.Offscreen }
            Canvas(look) {
                val fat = ((prefs.hyThick - 30) / 10f).coerceIn(0f, 1f)
                val gap = size.width * (.045f - .017f * fat)
                // единица уже остальных цифр
                val parts = time.map { if (it == '1') .8f else 1f }
                val cw = (size.width - gap * 3) / parts.sum()
                val t = min(cw * prefs.hyThick / 100f, size.height * .22f)
                val fill = Path()
                val lines = mutableListOf<Path>()
                val solid = mutableListOf<Path>()
                var x = 0f
                time.forEachIndexed { i, ch ->
                    val w = cw * parts[i]
                    digit(ch, x, w, size.height, t, .3f + .7f * prefs.hyRound / 100f, fill, lines, solid)
                    x += w + gap
                }
                // без шейдера (старый Android) — просто полупрозрачные белые цифры
                val paintColor = if (glass) Color.White else (tint?.first() ?: Color.White)
                val brush = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = paintColor.toArgb()
                    val edge = t * .5f * prefs.hyRound / 100f
                    if (edge > 0f) pathEffect = android.graphics.CornerPathEffect(edge)
                }
                val stroker = android.graphics.Paint().apply {
                    style = android.graphics.Paint.Style.STROKE
                    strokeWidth = t
                }
                // каждый штрих рисуется отдельно: общий контур заливал прорези в «8» и «9»
                lines.forEach {
                    val outline = android.graphics.Path()
                    stroker.getFillPath(it.asAndroidPath(), outline)
                    drawContext.canvas.nativeCanvas.drawPath(outline, brush)
                }
                drawContext.canvas.nativeCanvas.drawPath(fill.asAndroidPath(), brush)
                solid.forEach { drawContext.canvas.nativeCanvas.drawPath(it.asAndroidPath(), brush) }
            }
            if (edit) Canvas(
                Modifier.align(Alignment.BottomEnd).offset(18.dp, 18.dp).size(44.dp)
                    .pointerInput(unitPx) {
                        var ax = 0f; var ay = 0f
                        detectDragGestures { change, drag ->
                            change.consume()
                            val step = unitPx * (prefs.lockClockScale / 100f)
                            ax += drag.x * 2 / step; ay += drag.y * 2 / step
                            prefs.hyW = (prefs.hyW + ax.toInt()).coerceIn(100, 360); ax -= ax.toInt()
                            prefs.hyH = (prefs.hyH + ay.toInt()).coerceIn(60, 600); ay -= ay.toInt()
                        }
                    }
            ) {
                val s = Stroke(5.dp.toPx(), cap = StrokeCap.Round)
                drawArc(Color.White, 0f, 90f, false, Offset(-size.width * .2f, -size.height * .2f), Size(size.width * .85f, size.height * .85f), style = s)
            }
        }
    }
}

// Матовость 0 — прозрачное стекло с преломлением и яркой кромкой; 1 — ровная молочная заливка.
private const val HYPER_AGSL = """
uniform shader content;
uniform shader wall;
uniform shader soft;
uniform float2 origin;
uniform float2 off;
uniform float scl;
uniform float softScl;
uniform float bevel;
uniform float frost;
uniform float3 c1;
uniform float3 c2;
uniform float hgt;
uniform float tintOn;
float2 uv(float2 p, float s) { return (p - off) / s; }
half4 main(float2 fc) {
    float a = content.eval(fc).a;
    if (a <= 0.001) return half4(0.0);
    float2 n = float2(0.0);
    float inside = 0.0;
    for (int i = 0; i < 16; i++) {
        float ang = float(i) * 0.3926991;
        float2 d = float2(cos(ang), sin(ang));
        float far = content.eval(fc + d * bevel).a;
        float near = content.eval(fc + d * bevel * 0.45).a;
        n -= d * (far + near);
        inside += far + near;
    }
    float edge = clamp((1.0 - inside / 32.0) * 2.0, 0.0, 1.0);
    n = length(n) > 0.001 ? normalize(n) : float2(0.0);
    float2 sp = origin + fc;
    float2 bend = -n * bevel * 2.6 * edge * edge;
    float3 clear = float3(wall.eval(uv(sp + bend * 1.12, scl)).r, wall.eval(uv(sp + bend, scl)).g, wall.eval(uv(sp + bend * 0.88, scl)).b);
    float3 tint = mix(c1, c2, clamp(fc.y / hgt, 0.0, 1.0));
    clear = mix(clear, mix(float3(1.0), tint, tintOn), 0.07 + 0.33 * tintOn);
    float3 milk = mix(soft.eval(uv(sp, softScl)).rgb, mix(float3(1.0), tint, tintOn), 0.62 + 0.2 * tintOn);
    float3 col = mix(clear, milk, frost);
    float light = abs(dot(n, float2(-0.55, -0.83)));
    float rim = smoothstep(0.55, 0.95, edge);
    col += float3((rim * (0.2 + 0.75 * light * light) + edge * edge * 0.12) * (1.0 - 0.75 * frost));
    return half4(half3(clamp(col, 0.0, 1.0) * a), half(a));
}
"""

@RequiresApi(33)
@Composable
internal fun Modifier.hyperGlass(bmp: Bitmap, pos: () -> Offset, frost: Float, opacity: Float, tint: List<Color>?): Modifier {
    val dm = LocalContext.current.resources.displayMetrics
    val shader = remember { RuntimeShader(HYPER_AGSL) }
    val sharp = remember(bmp) { BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
    val blurred = BlurredCopy.get(bmp, 24f * dm.density, dm.widthPixels, dm.heightPixels)
    val soft = remember(blurred) { BitmapShader(blurred, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
    return graphicsLayer {
        // обе картинки растянуты на весь экран как ContentScale.Crop
        val s = max(dm.widthPixels.toFloat() / bmp.width, dm.heightPixels.toFloat() / bmp.height)
        val p = pos()
        shader.setInputShader("wall", sharp)
        shader.setInputShader("soft", soft)
        shader.setFloatUniform("origin", p.x, p.y)
        shader.setFloatUniform("off", (dm.widthPixels - bmp.width * s) / 2f, (dm.heightPixels - bmp.height * s) / 2f)
        shader.setFloatUniform("scl", s)
        shader.setFloatUniform("softScl", s * bmp.width / blurred.width)
        shader.setFloatUniform("bevel", 9f * density)
        shader.setFloatUniform("frost", frost)
        val a = tint?.first() ?: Color.White
        val b = tint?.last() ?: Color.White
        shader.setFloatUniform("c1", a.red, a.green, a.blue)
        shader.setFloatUniform("c2", b.red, b.green, b.blue)
        shader.setFloatUniform("hgt", size.height.coerceAtLeast(1f))
        shader.setFloatUniform("tintOn", if (tint == null) 0f else 1f)
        renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
        alpha = opacity
    }
}
