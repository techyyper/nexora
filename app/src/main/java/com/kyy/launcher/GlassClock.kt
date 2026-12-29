package com.kyy.launcher

import android.graphics.BitmapShader
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.annotation.RequiresApi
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import kotlin.math.max

/**
 * Стекло по форме букв: content — сами цифры (важна только их прозрачность), wall — картинка из настроек стекла.
 * Направление к краю буквы оценивается по соседним точкам, и картинка у края преломляется, как в линзе.
 */
private const val GLASS_DIGITS_AGSL = """
uniform shader content;
uniform shader wall;
uniform float2 origin;
uniform float2 off;
uniform float scl;
uniform float bevel;
uniform float dens;
uniform float bend;
uniform float fx;

float3 W(float2 sp) { return float3(wall.eval((sp - off) / scl).rgb); }

half4 main(float2 fc) {
    float a = float(content.eval(fc).a);
    if (a < 0.004) return half4(0.0);

    float2 g = float2(0.0);
    float sum = 0.0;
    float thin = 0.0;
    for (int i = 0; i < 12; i++) {
        float ang = float(i) * 0.5235988;
        float2 d = float2(cos(ang), sin(ang));
        float far = float(content.eval(fc + d * bevel).a);
        float near = float(content.eval(fc + d * bevel * 0.5).a);
        g += d * (far + near);
        sum += far + near;
        thin += float(content.eval(fc + d * 1.4 * dens).a);
    }
    float2 n = length(g) > 0.001 ? -normalize(g) : float2(0.0);
    float prof = clamp((1.0 - sum / 24.0) * 1.8, 0.0, 1.0);   // 1 у края буквы, 0 в глубине
    float rimw = clamp((1.0 - thin / 12.0) * 2.2, 0.0, 1.0);  // тонкая кромка

    float2 sp = origin + fc;
    float amt = bevel * (1.2 + 2.4 * bend) * prof * prof;
    float dd = amt * 0.22 * fx;
    float3 col = float3(W(sp + n * (amt + dd)).r, W(sp + n * amt).g, W(sp + n * (amt - dd)).b);

    // чуть светлее фона, чтобы цифры читались на той же картинке
    col = mix(col, float3(1.0), 0.16 + 0.10 * prof);
    float light = dot(n, float2(-0.7071, -0.7071));
    float spec = pow(max(light, 0.0), 2.0) + 0.6 * pow(max(-light, 0.0), 2.0);
    col += float3(rimw * (0.25 + 0.65 * spec) + prof * spec * 0.18);
    return half4(half3(clamp(col, 0.0, 1.0) * a), half(a));
}
"""

/** Превращает белые цифры под этим модификатором в стекло. */
@RequiresApi(33)
@Composable
fun Modifier.glassDigits(size: Dp, opacity: Float): Modifier {
    val ctx = LocalContext.current
    val v = (ctx as? MainActivity)?.resume?.intValue ?: 0
    val bmp = remember(v, WallSnap.revision, prefs.glassPicBlur, prefs.glassPicDim) { WallSnap.get(ctx, v) } ?: return this
    val shader = remember { RuntimeShader(GLASS_DIGITS_AGSL) }
    val wall = remember(bmp) { BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
    var pos by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { pos = it.positionInWindow() }.graphicsLayer {
        val dm = ctx.resources.displayMetrics
        val sw = dm.widthPixels.toFloat()
        val sh = dm.heightPixels.toFloat()
        // картинка растянута на экран так же, как у остального стекла (ContentScale.Crop)
        val scl = max(sw / bmp.width, sh / bmp.height)
        shader.setInputShader("wall", wall)
        shader.setFloatUniform("origin", pos.x, pos.y)
        shader.setFloatUniform("off", (sw - bmp.width * scl) / 2f, (sh - bmp.height * scl) / 2f)
        shader.setFloatUniform("scl", scl)
        shader.setFloatUniform("bevel", (size.toPx() * 0.07f).coerceAtLeast(3f * density))
        shader.setFloatUniform("dens", density)
        shader.setFloatUniform("bend", prefs.glassBend / 100f)
        shader.setFloatUniform("fx", if (prefs.glassRefractOn) prefs.glassRefract / 100f else 0f)
        renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
        alpha = opacity
    }
}
