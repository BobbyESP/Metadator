/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.backdrop

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush

/**
 * Renders the backdrop in a single AGSL shader pass with four drifting, warping color fields,
 * followed by the surface veil, vignette, and dither to prevent banding.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun LiquidMeshBackdrop(
    palette: AnimatedBackdropPalette,
    veil: BackdropVeil,
    drift: BackdropDrift,
    modifier: Modifier,
) {
    val shader = remember { RuntimeShader(LiquidMeshShaderSource) }
    val brush = remember(shader) { ShaderBrush(shader) }

    Box(
        modifier.clipToBounds().drawWithCache {
            shader.setFloatUniform(
                "u_resolution",
                size.width.coerceAtLeast(1f),
                size.height.coerceAtLeast(1f),
            )
            onDrawBehind {
                shader.setFloatUniform("u_time", drift.timeSeconds)
                shader.setColorUniform("u_c0", palette.c0.value)
                shader.setColorUniform("u_c1", palette.c1.value)
                shader.setColorUniform("u_c2", palette.c2.value)
                shader.setColorUniform("u_c3", palette.c3.value)
                shader.setColorUniform("u_surface", veil.surface)
                shader.setFloatUniform("u_veil", veil.alpha())
                shader.setFloatUniform("u_vignette", veil.vignetteAlpha())
                drawRect(brush)
            }
        }
    )
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun RuntimeShader.setColorUniform(name: String, color: Color) {
    setFloatUniform(name, color.red, color.green, color.blue)
}

private const val LiquidMeshShaderSource =
    """
uniform float2 u_resolution;
uniform float u_time;
uniform float3 u_c0;
uniform float3 u_c1;
uniform float3 u_c2;
uniform float3 u_c3;
uniform float3 u_surface;
uniform float u_veil;
uniform float u_vignette;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / u_resolution;
    float aspect = u_resolution.x / max(u_resolution.y, 1.0);

    float t = u_time * 0.22;
    float2 warped = uv;
    warped.x += 0.08 * sin(uv.y * 3.1 + t * 1.15) + 0.05 * cos(uv.x * 2.4 - t * 0.85);
    warped.y += 0.08 * cos(uv.x * 2.9 - t * 0.95) + 0.05 * sin(uv.y * 2.2 + t * 1.05);

    float2 p0 = float2(0.24 + 0.20 * sin(t * 0.91),        0.22 + 0.18 * cos(t * 0.73));
    float2 p1 = float2(0.78 + 0.18 * cos(t * 0.67 + 1.2),  0.26 + 0.20 * sin(t * 0.83 + 0.4));
    float2 p2 = float2(0.26 + 0.19 * cos(t * 0.79 + 2.5),  0.78 + 0.18 * sin(t * 0.61 + 1.1));
    float2 p3 = float2(0.76 + 0.20 * sin(t * 0.63 + 3.7),  0.76 + 0.19 * cos(t * 0.89 + 2.0));

    float2 scale = aspect > 1.0 ? float2(aspect * 0.65, 1.0) : float2(1.0, (1.0 / aspect) * 0.65);
    float d0 = length((warped - p0) * scale);
    float d1 = length((warped - p1) * scale);
    float d2 = length((warped - p2) * scale);
    float d3 = length((warped - p3) * scale);

    float w0 = exp(-2.3 * d0 * d0);
    float w1 = exp(-2.3 * d1 * d1);
    float w2 = exp(-2.3 * d2 * d2);
    float w3 = exp(-2.3 * d3 * d3);
    float wSum = w0 + w1 + w2 + w3 + 0.0001;

    float3 mesh = (u_c0 * w0 + u_c1 * w1 + u_c2 * w2 + u_c3 * w3) / wSum;
    float3 col = mix(mesh, u_surface, u_veil);

    float2 centered = (uv - 0.5) * 2.0;
    float vig = smoothstep(0.55, 1.45, length(centered));
    col = mix(col, float3(0.0), vig * u_vignette);

    // Half a step of noise either way hides the steps of an 8-bit gradient.
    float dither = fract(52.9829189 * fract(dot(fragCoord, float2(0.06711056, 0.00583715)))) - 0.5;
    col = clamp(col + dither / 255.0, 0.0, 1.0);

    return half4(half3(col), 1.0);
}
"""
