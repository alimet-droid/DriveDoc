package com.example.ui.player

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.view.View
import kotlin.math.abs

enum class VideoFilterPreset(
    val titleTr: String,
    val badgeLabel: String
) {
    ORIGINAL("Orijinal", ""),
    HD_SHARP("HD Netlik", "HD"),
    VIVID_HDR("Canlı HDR", "HDR"),
    CINEMA("Sinema", "CINE"),
    NIGHT_CARE("Gece Modu", "GECE"),
    HIGH_CONTRAST("Yüksek Kontrast", "KNT"),
    MONOCHROME("Siyah-Beyaz", "S/B")
}

data class VideoFilterConfig(
    val preset: VideoFilterPreset = VideoFilterPreset.ORIGINAL,
    val sharpness: Float = 0f,       // 0.0 .. 1.0 (HD unsharp-mask clarity)
    val brightness: Float = 0f,      // -0.30 .. +0.30
    val contrast: Float = 1f,        // 0.70 .. 1.45
    val saturation: Float = 1f,      // 0.0 .. 1.70
    val warmth: Float = 0f,          // -0.4 .. +0.8
    val monochrome: Float = 0f       // 0.0 or 1.0
) {
    val isIdentity: Boolean
        get() = sharpness < 0.01f &&
            abs(brightness) < 0.01f &&
            abs(contrast - 1f) < 0.01f &&
            abs(saturation - 1f) < 0.01f &&
            abs(warmth) < 0.01f &&
            monochrome < 0.01f

    val activeBadge: String?
        get() = when {
            isIdentity -> null
            preset != VideoFilterPreset.ORIGINAL -> preset.badgeLabel
            sharpness >= 0.25f -> "HD"
            else -> "FLT"
        }

    companion object {
        fun fromPreset(preset: VideoFilterPreset): VideoFilterConfig = when (preset) {
            VideoFilterPreset.ORIGINAL -> VideoFilterConfig(preset = preset)
            VideoFilterPreset.HD_SHARP -> VideoFilterConfig(
                preset = preset,
                sharpness = 0.78f,
                brightness = 0.02f,
                contrast = 1.14f,
                saturation = 1.12f,
                warmth = 0f
            )
            VideoFilterPreset.VIVID_HDR -> VideoFilterConfig(
                preset = preset,
                sharpness = 0.55f,
                brightness = 0.04f,
                contrast = 1.22f,
                saturation = 1.38f,
                warmth = 0.08f
            )
            VideoFilterPreset.CINEMA -> VideoFilterConfig(
                preset = preset,
                sharpness = 0.25f,
                brightness = -0.02f,
                contrast = 1.16f,
                saturation = 0.94f,
                warmth = 0.35f
            )
            VideoFilterPreset.NIGHT_CARE -> VideoFilterConfig(
                preset = preset,
                sharpness = 0.15f,
                brightness = 0.05f,
                contrast = 0.96f,
                saturation = 0.88f,
                warmth = 0.65f
            )
            VideoFilterPreset.HIGH_CONTRAST -> VideoFilterConfig(
                preset = preset,
                sharpness = 0.65f,
                brightness = 0f,
                contrast = 1.34f,
                saturation = 1.10f,
                warmth = 0f
            )
            VideoFilterPreset.MONOCHROME -> VideoFilterConfig(
                preset = preset,
                sharpness = 0.35f,
                brightness = 0.01f,
                contrast = 1.18f,
                saturation = 0f,
                monochrome = 1f
            )
        }
    }
}

/**
 * Applies real-time GPU video enhancement filters directly to a [android.view.TextureView]
 * without interrupting ExoPlayer playback or causing pipeline black flashes:
 * - Android 13+ (API 33+): Real AGSL 3x3 Unsharp-Mask HD Sharpening + Color Grading RuntimeShader.
 * - Android 12 (API 31-32): GPU RenderEffect ColorMatrixColorFilter.
 * - Android 7-11 (API 24-30): Hardware-layered ColorMatrixColorFilter Paint.
 */
object VideoFilterEngine {

    private const val AGSL_HD_FILTER_SHADER = """
        uniform shader inputShader;
        uniform float sharpness;
        uniform float brightness;
        uniform float contrast;
        uniform float saturation;
        uniform float warmth;
        uniform float monochrome;

        half4 main(float2 coord) {
            half4 center = inputShader.eval(coord);
            half3 rgb = center.rgb;
            if (sharpness > 0.01) {
                half3 n = inputShader.eval(coord + float2(0.0, -1.0)).rgb;
                half3 s = inputShader.eval(coord + float2(0.0,  1.0)).rgb;
                half3 e = inputShader.eval(coord + float2( 1.0, 0.0)).rgb;
                half3 w = inputShader.eval(coord + float2(-1.0, 0.0)).rgb;
                half3 blur = (n + s + e + w) * 0.25;
                rgb = rgb + (rgb - blur) * (sharpness * 1.45);
            }
            rgb = (rgb - 0.5) * contrast + 0.5 + brightness;
            float luma = dot(rgb, half3(0.299, 0.587, 0.114));
            rgb = mix(half3(luma), rgb, saturation * (1.0 - monochrome));
            rgb.r += warmth * 0.08;
            rgb.b -= warmth * 0.11;
            return half4(clamp(rgb, 0.0, 1.0), center.a);
        }
    """

    fun applyToView(view: View, config: VideoFilterConfig) {
        if (config.isIdentity) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                view.setRenderEffect(null)
            }
            view.setLayerType(View.LAYER_TYPE_NONE, null)
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val appliedShader = try {
                val shader = RuntimeShader(AGSL_HD_FILTER_SHADER).apply {
                    setFloatUniform("sharpness", config.sharpness.coerceIn(0f, 1f))
                    setFloatUniform("brightness", config.brightness.coerceIn(-0.4f, 0.4f))
                    setFloatUniform("contrast", config.contrast.coerceIn(0.6f, 1.6f))
                    setFloatUniform("saturation", config.saturation.coerceIn(0f, 2f))
                    setFloatUniform("warmth", config.warmth.coerceIn(-0.5f, 1f))
                    setFloatUniform("monochrome", config.monochrome.coerceIn(0f, 1f))
                }
                view.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "inputShader"))
                true
            } catch (_: Throwable) {
                false
            }
            if (appliedShader) return
        }

        val colorFilter = ColorMatrixColorFilter(buildColorMatrix(config))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            view.setRenderEffect(RenderEffect.createColorFilterEffect(colorFilter))
        } else {
            val paint = Paint().apply { this.colorFilter = colorFilter }
            view.setLayerType(View.LAYER_TYPE_HARDWARE, paint)
        }
    }

    private fun buildColorMatrix(config: VideoFilterConfig): ColorMatrix {
        val result = ColorMatrix()

        // 1. Saturation / Monochrome
        val sat = if (config.monochrome > 0.5f) 0f else config.saturation.coerceIn(0f, 2f)
        if (abs(sat - 1f) > 0.01f) {
            val satMatrix = ColorMatrix().apply { setSaturation(sat) }
            result.postConcat(satMatrix)
        }

        // 2. Contrast + Brightness + subtle sharpness contrast boost on pre-API 33 devices
        val effectiveContrast = (config.contrast + config.sharpness * 0.12f).coerceIn(0.65f, 1.6f)
        val translate = (-0.5f * effectiveContrast + 0.5f + config.brightness) * 255f
        val rBoost = 1f + (config.warmth * 0.09f)
        val bBoost = (1f - (config.warmth * 0.12f)).coerceAtLeast(0.65f)
        val contrastWarmthMatrix = ColorMatrix(
            floatArrayOf(
                effectiveContrast * rBoost, 0f, 0f, 0f, translate,
                0f, effectiveContrast, 0f, 0f, translate,
                0f, 0f, effectiveContrast * bBoost, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        result.postConcat(contrastWarmthMatrix)
        return result
    }
}
