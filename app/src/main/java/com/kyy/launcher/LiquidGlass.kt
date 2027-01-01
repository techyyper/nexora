package com.kyy.launcher

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.max
import kotlin.math.min

/**
 * Liquid Glass: одна настройка. refract (0..100) задаёт силу всего эффекта сразу: изгиб обоев на кромке,
 * лёгкую радужную окантовку и «жидкое» искажение внутри. Блики, ширина линзы, насыщенность и свет подобраны
 * один раз и не настраиваются. Вторая настройка, прозрачность, живёт отдельно (через альфу подкраски).
 */
class LiquidParams(val edge: Int, val bend: Int, val refract: Int)

/** Тема «Liquid Glass»: всё в стекле, без плашек Material. */
fun glassUi() = prefs.uiStyle == "glass"

/** Подложка внутренних плиток на стеклянных панелях; в Material остаётся цвет темы. */
fun glassFill(c: Color): Color = if (glassUi()) Color.White.copy(alpha = .12f) else c

fun folderLiquid() = LiquidParams(prefs.glassEdge, prefs.glassBend, if (prefs.glassRefractOn) prefs.glassRefract else 0)

fun dockLiquid() = folderLiquid()

/** Шейдер использует RuntimeShader, он есть с Android 13. */
fun liquidSupported() = Build.VERSION.SDK_INT >= 33

/**
 * AGSL: плашка со скруглёнными углами. У кромки обои «загибаются» как через толстую линзу (точка выборки
 * смещается вдоль нормали), каждый цвет чуть по-своему, внутри плавная волна, середина слегка увеличена.
 * Поверх: тонкая светлая кромка по всему контуру, яркие блики сверху-слева и снизу-справа, мягкий блик сверху.
 */
private const val LIQUID_AGSL = """
// Lumi Glass: стекло как выпуклая капля. Из высоты поверхности берётся нормаль,
// по ней преломляется луч, считаются отражение по Френелю и два блика.
uniform shader wall;
uniform float2 size;
uniform float2 origin;
uniform float2 off;
uniform float scl;
uniform float radius;
uniform float edge;
uniform float bend;
uniform float fx;
uniform float bevel;
uniform float dens;
uniform float4 tint;

float box(float2 p, float2 h, float r) {
    float2 q = abs(p) - h + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}
float3 bg(float2 s) { return float3(wall.eval((s - off) / scl).rgb); }

// мягкое размытие: 12 выборок по спирали (золотой угол)
float3 frost(float2 s, float rad) {
    float3 sum = bg(s);
    for (int i = 1; i <= 12; i++) {
        float a = float(i) * 2.39996;
        float d = sqrt(float(i) / 12.0) * rad;
        sum += bg(s + float2(cos(a), sin(a)) * d);
    }
    return sum / 13.0;
}

half4 main(float2 fc) {
    float2 h = size * 0.5;
    float2 p = fc - h;
    float r = min(radius, min(h.x, h.y));
    float sd = box(p, h, r);
    float2 n2 = float2(box(p + float2(1.0, 0.0), h, r) - box(p - float2(1.0, 0.0), h, r),
                       box(p + float2(0.0, 1.0), h, r) - box(p - float2(0.0, 1.0), h, r));
    n2 = n2 / max(length(n2), 0.0001);

    // четверть окружности: круто у края, плоско в середине
    float x = clamp(1.0 + sd / bevel, 0.0, 1.0);
    float z = sqrt(max(1.0 - x * x, 0.03));
    float3 n = normalize(float3(n2 * x, z));

    float push = bevel * (0.35 + 1.3 * bend + 0.5 * fx);
    float2 s = origin + fc;
    float2 bendv = -n.xy * push * x * x;
    float rad = (2.0 + 9.0 * edge) * dens;
    float3 col = frost(s + bendv, rad);
    float disp = 0.14 * fx;
    col.r = mix(col.r, bg(s + bendv * (1.0 + disp)).r, 0.5 * x);
    col.b = mix(col.b, bg(s + bendv * (1.0 - disp)).b, 0.5 * x);

    float lum = dot(col, float3(0.2126, 0.7152, 0.0722));
    col = mix(float3(lum), col, 1.25) * 1.04 + 0.025;
    col = mix(col, tint.rgb, tint.a);

    float fres = pow(1.0 - n.z, 3.0);
    float3 l1 = normalize(float3(-0.55, -0.75, 0.40));
    float3 l2 = normalize(float3(0.55, 0.75, 0.40));
    float spec = pow(max(dot(n, l1), 0.0), 14.0) + 0.6 * pow(max(dot(n, l2), 0.0), 14.0);
    float line = 1.0 - smoothstep(0.0, 1.6 * dens, -sd);
    col += fres * 0.16 + spec * 0.55 + line * (0.14 + 0.35 * abs(dot(n2, l1.xy)));

    float a = clamp(0.5 - sd, 0.0, 1.0);
    return half4(half3(clamp(col, 0.0, 1.0) * a), half(a));
}
"""

/**
 * Слой «жидкого стекла» по размеру плашки. boundsLeft/Top — положение плашки в окне (px), bmp — копия обоев (WallSnap).
 * tint/tintAlpha — цвет и плотность подкраски (из «Прозрачности»).
 */
@RequiresApi(33)
@Composable
fun LiquidGlassLayer(
    modifier: Modifier, shape: Shape, bmp: Bitmap,
    boundsLeft: Float, boundsTop: Float,
    p: LiquidParams, tint: Color, tintAlpha: Float,
    /** Если задан, положение плашки на экране берётся из него при каждой отрисовке (листание страниц без перекомпозиции). */
    boundsProvider: (() -> androidx.compose.ui.geometry.Offset)? = null
) {
    val ctx = LocalContext.current
    val dm = ctx.resources.displayMetrics
    val density = LocalDensity.current
    val shader = remember { RuntimeShader(LIQUID_AGSL) }
    val bmpShader = remember(bmp) { BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
    val brush = remember(shader) { ShaderBrush(shader) }
    Box(
        modifier.drawBehind {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@drawBehind
            val sw = dm.widthPixels.toFloat()
            val sh = dm.heightPixels.toFloat()
            // обои на экране растянуты как ContentScale.Crop
            val scl = max(sw / bmp.width, sh / bmp.height)
            val offX = (sw - bmp.width * scl) / 2f
            val offY = (sh - bmp.height * scl) / 2f
            val r = when (val o = shape.createOutline(size, layoutDirection, density)) {
                is Outline.Rounded -> o.roundRect.topLeftCornerRadius.x
                is Outline.Rectangle -> 0f
                else -> min(w, h) * 0.3f   // сложные формы: кромка по скруглённому прямоугольнику
            }
            val dens = this.density
            shader.setInputShader("wall", bmpShader)
            shader.setFloatUniform("size", w, h)
            val bo = boundsProvider?.invoke()
            shader.setFloatUniform("origin", bo?.x ?: boundsLeft, bo?.y ?: boundsTop)
            shader.setFloatUniform("off", offX, offY)
            shader.setFloatUniform("scl", scl)
            shader.setFloatUniform("radius", r)
            shader.setFloatUniform("edge", p.edge / 100f)
            shader.setFloatUniform("bend", p.bend / 100f)
            shader.setFloatUniform("fx", p.refract / 100f)
            shader.setFloatUniform("bevel", (min(w, h) * 0.42f).coerceIn(16f * dens, 44f * dens))
            shader.setFloatUniform("dens", dens)
            shader.setFloatUniform("tint", tint.red, tint.green, tint.blue, tintAlpha)
            drawRect(brush)
        }
    ) {}
}

/**
 * Размытый фон для окон в теме Liquid Glass (меню приложений, настройки). Рисует ту же картинку, что преломляет стекло,
 * сильно размытую и затемнённую; сквозь него не просвечивает рабочий стол.
 */
@Composable
fun GlassBackdrop(modifier: Modifier = Modifier, dim: Float = .45f) {
    val ctx = LocalContext.current
    val v = (ctx as? MainActivity)?.resume?.intValue ?: 0
    val bmp = remember(v, WallSnap.revision) { WallSnap.get(ctx, v) }
    val dm = ctx.resources.displayMetrics
    // размываем один раз заранее: живое размытие во весь экран пересчитывалось на каждом кадре прокрутки
    val soft = bmp?.let { BlurredCopy.get(it, 16f * dm.density, dm.widthPixels, dm.heightPixels) }
    Box(modifier.background(Color.Black)) {
        if (soft != null) Image(
            soft.asImageBitmap(), null,
            Modifier.fillMaxSize().graphicsLayer { scaleX = 1.12f; scaleY = 1.12f },
            contentScale = ContentScale.Crop
        )
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim)))
    }
}

/** В теме Liquid Glass плашка из настоящего стекла, иначе обычная плашка цвета. */
@Composable
fun GlassOr(
    shape: Shape, color: Color, modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit
) {
    if (glassUi()) GlassPlate(
        shape, color, true, prefs.glassTransp, 0, "mono_black", modifier, contentAlignment, folderLiquid(), content
    ) else Box(modifier.clip(shape).background(color), contentAlignment = contentAlignment, content = content)
}
