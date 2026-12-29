package com.kyy.launcher

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.annotation.RequiresApi
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.max

/** Жидкие иконки работают только с шейдером (Android 13+). */
fun iconGlassActive() = cherryOn() && prefs.iconGlassOn && liquidSupported()

internal fun tintStrength() = prefs.liStrength.coerceIn(0, 100) / 100f

/** Цвет тонированных значков: оттенок из палитры (обои или выбранный акцент) либо с ползунка. */
@Composable
internal fun glassTintColor(): Color {
    var hue = prefs.liHue.toFloat().coerceIn(0f, 360f)
    val strength = tintStrength()
    var sat = strength
    if (prefs.liHueAuto) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(MaterialTheme.colorScheme.primary.toArgb(), hsv)
        hue = hsv[0]
        if (hsv[1] < .05f) sat = 0f   // монохромная палитра остаётся серой
    }
    val bright = (prefs.liBright / 100f).coerceIn(0f, 1f)
    return Color.hsv(hue, sat, 1f + (bright - 1f) * strength)   // на нуле чистый белый, как у прозрачных
}

private const val ICON_AGSL = """
uniform shader backdrop;
uniform float useImage;
uniform float2 size;
uniform float rounding;
uniform float band;
uniform float amount;
uniform float light;
uniform float dispersion;
uniform float vibrancy;
uniform float blur;
uniform float saturation;
uniform float lightening;
uniform float bloom;
uniform float spread;
uniform float4 tint;

float3 tap(float2 q) { return float3(backdrop.eval(q).rgb); }

float3 soft(float2 q) {
    if (blur < 0.5) return tap(q);
    float3 sum = tap(q) * 2.0;
    for (int i = 0; i < 12; i++) {
        float a = float(i) * 2.39996;
        float r = blur * sqrt((float(i) + 0.5) / 12.0);
        sum += tap(q + float2(cos(a), sin(a)) * r);
    }
    return sum / 14.0;
}

half4 main(float2 xy) {
    float2 hb = size * 0.5;
    float2 c = xy - hb;
    float r = min(size.x, size.y) * rounding;
    float2 q = abs(c) - hb + r;
    float2 o = max(q, float2(0.0));
    float len = length(o);
    float d = len + min(max(q.x, q.y), 0.0) - r;
    float2 axis = q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0);
    float2 n = sign(c) * (len > 0.0001 ? o / max(len, 0.0001) : axis);
    float t = clamp(1.0 + d / max(band, 0.5), 0.0, 1.0);
    float2 bent = n;
    bent.x += clamp(c.x / hb.x, -1.0, 1.0) * abs(n.y) * 0.8;
    float2 at = xy - bent * (1.0 - sqrt(max(0.0, 1.0 - t * t))) * amount;
    float3 col = tint.rgb;
    float a = tint.a;
    if (useImage > 0.5) {
        float3 img = soft(at);
        if (dispersion > 0.01) {
            float2 s = n * t * t * min(amount * 0.22, min(size.x, size.y) * 0.025) * dispersion;
            img.r = tap(at + s).r;
            img.b = tap(at - s).b;
        }
        float luma = dot(img, float3(0.2126, 0.7152, 0.0722));
        img = clamp(mix(float3(luma), img, vibrancy * saturation), 0.0, 1.0);
        img = lightening > 0.0 ? mix(img, float3(1.0), lightening) : img * (1.0 + lightening);
        if (bloom > 0.0) {
            float3 halo = max(tap(at + float2(spread, spread)), tap(at - float2(spread, spread)));
            float lift = smoothstep(0.44, 0.89, dot(halo, float3(0.2126, 0.7152, 0.0722)));
            img += (1.0 - img) * lift * bloom;
        }
        col = mix(img, tint.rgb, tint.a);
        a = 1.0;
    }
    float side = abs(dot(n, float2(0.7071, 0.7071)));
    float rim = 1.0 - smoothstep(0.0, max(1.0, min(size.x, size.y) * 0.035), abs(d));
    float shine = clamp(side * rim * light, 0.0, 1.0);
    col = mix(col, float3(1.0), shine);
    a = max(a, shine);
    return half4(half3(col * a), half(a));
}
"""

/** Один шейдер на все значки: компилировать его для каждой ячейки списка дорого. */
@RequiresApi(33)
private object IconGlass {
    val shader = RuntimeShader(ICON_AGSL)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
}

/** Стеклянный значок по модели CherryPick Icons: линза по обоям и выделенный из значка рисунок. */
@RequiresApi(33)
@Composable
fun GlassAppIcon(app: AppInfo, size: Dp) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val resumeV = (ctx as? MainActivity)?.resume?.intValue ?: 0
    val wall = remember(resumeV, WallSnap.revision) { WallSnap.get(ctx, resumeV) }
    if (wall == null) { PlainAppIcon(app, size); return }

    // Набор значков и своя картинка берутся как есть, остальные — родной значок в полных цветах
    val custom = prefs.iconPack.isNotEmpty() || !AppOverrides.pack(app.pkg).isNullOrEmpty() || AppOverrides.stamp(app.pkg) != 0L
    val own = glassTintColor()
    val look = prefs.liLook
    val glyphTint: Int? = when (look) {
        1 -> Color.White.toArgb()
        // на сильной покраске светлой плашки белый рисунок не читается, поэтому он темнеет
        2 -> (if (tintStrength() >= .6f && own.luminance() > .45f) lerp(own, Color.Black, .75f)
              else lerp(Color.White, lerp(own, Color.White, .75f), (prefs.liStrength / 10) / 10f)).toArgb()
        else -> null
    }
    val fromPack = if (custom) rememberAppIconRes(app)?.first else null
    // готовый рисунок берём из кэша: иначе при прокрутке списка он вырезается заново для каждой ячейки
    val glyphKey = "${app.pkg}|$glyphTint|${System.identityHashCode(fromPack)}"
    var glyph by remember(glyphKey) { mutableStateOf(IconCache.glyphs.get(glyphKey)) }
    LaunchedEffect(glyphKey) {
        if (glyph != null || (custom && fromPack == null)) return@LaunchedEffect
        glyph = withContext(Dispatchers.Default) {
            runCatching {
                val source = fromPack?.asAndroidBitmap() ?: renderIcon(ctx, app, false, 0, android.graphics.Color.WHITE)
                val (bitmap, plate) = extractGlyph(source, glyphTint)
                bitmap.asImageBitmap() to plate
            }.getOrNull()
        }?.also { IconCache.glyphs.put(glyphKey, it) }
    }

    val shapeName = AppOverrides.shapeName(app.pkg)
    val shape = shapeOf(shapeName)
    val rounding = when (shapeName) {
        "square" -> prefs.squareCorner.coerceIn(0, 50) / 100f
        "squircle" -> .34f
        "rounded" -> .22f
        else -> .5f
    }
    val base = when (look) {
        1 -> Color.White
        2 -> own
        else -> glyph?.let { Color(it.second) } ?: Color.White
    }
    val auto = if (look == 1) 20 else 46
    // у тонированных плотность задаёт «Сила покраски»: 0 — как прозрачные, 100 — сочный цвет
    val alpha = if (look == 2) .2f + .72f * tintStrength()
        else (if (prefs.liOpacity >= 0) prefs.liOpacity else auto) / 100f
    val tint = base.copy(alpha = alpha)

    val shader = IconGlass.shader
    val paint = IconGlass.paint
    val dm = ctx.resources.displayMetrics
    val blurPx = prefs.liBlur * dm.density * if (prefs.liMaterial == 0) .9f else .35f
    // матовость 0 — жидкое стекло: шейдер сам берёт редкие выборки по резкой картинке, отсюда переливы.
    // 100 — гладкое матовое: картинка размыта заранее, выборок в шейдере нет. Между ними плавный переход.
    val frost = prefs.liFrost.coerceIn(0, 100) / 100f
    val sigma = blurPx / 2f * frost
    val backdrop = if (sigma < .25f || prefs.liMaterial == 2) wall
        else BlurredCopy.get(wall, sigma, dm.widthPixels, dm.heightPixels)
    val wallShader = remember(backdrop) {
        BitmapShader(backdrop, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            .apply { if (backdrop !== wall) filterMode = BitmapShader.FILTER_MODE_LINEAR }
    }
    val matrix = remember { android.graphics.Matrix() }
    // положение читается при отрисовке: при листании страниц ничего не перекомпонуется
    val pos = remember { floatArrayOf(0f, 0f) }
    var tick by remember { mutableIntStateOf(0) }
    Box(
        Modifier.size(size)
            .onGloballyPositioned {
                val sc = IntArray(2); val wc = IntArray(2)
                view.getLocationOnScreen(sc); view.getLocationInWindow(wc)
                val w = it.positionInWindow()
                val nx = w.x + (sc[0] - wc[0]); val ny = w.y + (sc[1] - wc[1])
                if (nx != pos[0] || ny != pos[1]) { pos[0] = nx; pos[1] = ny; tick++ }
            }
            .clip(shape)
            .drawBehind {
                tick
                val scale = max(dm.widthPixels.toFloat() / backdrop.width, dm.heightPixels.toFloat() / backdrop.height)
                matrix.setScale(scale, scale)
                matrix.postTranslate(
                    (dm.widthPixels - backdrop.width * scale) / 2f - pos[0],
                    (dm.heightPixels - backdrop.height * scale) / 2f - pos[1],
                )
                wallShader.setLocalMatrix(matrix)
                val edge = minOf(this.size.width, this.size.height)
                val lens = prefs.liMaterial == 1
                shader.setInputShader("backdrop", wallShader)
                shader.setFloatUniform("useImage", if (prefs.liMaterial != 2) 1f else 0f)
                shader.setFloatUniform("size", this.size.width, this.size.height)
                shader.setFloatUniform("rounding", rounding)
                shader.setFloatUniform("band", edge * (.025f + prefs.liEdge * .00225f))
                shader.setFloatUniform("amount", if (lens) edge * prefs.liRefraction * .0018f else 0f)
                shader.setFloatUniform("light", if (lens) prefs.liHighlight * .0035f else 0f)
                shader.setFloatUniform("dispersion", if (lens) prefs.liDispersion * .01f else 0f)
                shader.setFloatUniform("vibrancy", prefs.liVibrancy * .01f)
                shader.setFloatUniform("blur", blurPx * (1f - frost))
                shader.setFloatUniform("saturation", prefs.liSaturation * .01f)
                shader.setFloatUniform("lightening", (prefs.liLightening - 50) * .006f)
                shader.setFloatUniform("bloom", prefs.liBloom * .01f)
                shader.setFloatUniform("spread", density * prefs.liSpread * .08f)
                shader.setFloatUniform("tint", tint.red, tint.green, tint.blue, tint.alpha)
                paint.shader = shader
                drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, this.size.width, this.size.height, paint) }
            },
        contentAlignment = Alignment.Center
    ) {
        glyph?.let { Image(it.first, app.label, Modifier.fillMaxSize()) }
    }
}
