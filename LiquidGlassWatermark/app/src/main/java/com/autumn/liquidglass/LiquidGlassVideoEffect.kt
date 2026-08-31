package com.autumn.liquidglass

import android.graphics.Bitmap
import android.opengl.GLES20.GL_TRIANGLE_STRIP
import android.opengl.GLES20.glDrawArrays
import android.opengl.GLES20.glViewport
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect

class LiquidGlassVideoEffect(
    private val assets: VideoWatermarkAssets
) : GlEffect {
    override fun toGlShaderProgram(context: android.content.Context, useHdr: Boolean) =
        LiquidGlassVideoShaderProgram(assets)
}

class LiquidGlassVideoShaderProgram(
    private val assets: VideoWatermarkAssets
) : BaseGlShaderProgram(false, 1) {
    private var program: GlProgram? = null
    private var overlayTextureId = -1
    private var width = -1
    private var height = -1

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        width = inputWidth
        height = inputHeight
        if (program == null) {
            program = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER).also { target ->
                target.setBufferAttribute(
                    "aPosition",
                    floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f),
                    2
                )
            }
        }
        if (overlayTextureId >= 0) {
            GlUtil.deleteTexture(overlayTextureId)
        }
        overlayTextureId = GlUtil.createTexture(assets.overlay)
        return Size(inputWidth, inputHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        val target = program ?: return
        target.use()
        target.setSamplerTexIdUniform("image", inputTexId, 0)
        target.setSamplerTexIdUniform("overlay", overlayTextureId, 1)
        target.setFloatsUniform(
            "resolution",
            floatArrayOf(width.toFloat(), height.toFloat())
        )
        target.setFloatsUniform(
            "center",
            floatArrayOf(assets.center.first, assets.center.second)
        )
        target.setFloatsUniform(
            "halfSize",
            floatArrayOf(assets.halfSize.first, assets.halfSize.second)
        )
        target.setFloatUniform("radius", assets.radius)
        target.setFloatUniform("layoutScale", assets.layoutScale)
        target.setFloatUniform("refraction", assets.settings.glass.refraction * assets.layoutScale)
        target.setFloatUniform("thickness", assets.settings.glass.thickness)
        target.setFloatUniform("dispersion", assets.settings.glass.dispersion * assets.layoutScale)
        target.setFloatUniform("blurRadius", assets.settings.glass.blur * assets.layoutScale)
        target.setFloatUniform("tint", assets.settings.glass.tint)
        target.setFloatUniform("temperature", assets.settings.glass.temperature)
        target.setFloatUniform("brightness", assets.settings.glass.brightness)
        target.setFloatUniform("contrast", assets.settings.glass.contrast)
        target.setFloatUniform("saturation", assets.settings.glass.saturation)
        target.setFloatUniform("bevelWidth", assets.settings.glass.bevel * assets.layoutScale)
        target.setFloatUniform("rimStrength", assets.settings.glass.rim)
        target.setFloatUniform("shadowOpacity", assets.settings.glass.shadow)
        target.setFloatUniform("outlineStrength", assets.settings.glass.outline)
        target.bindAttributesAndUniforms()

        glViewport(0, 0, width, height)
        target.getAttributeArrayLocationAndEnable("aPosition")
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
        GlUtil.checkGlError()
    }

    override fun release() {
        program?.delete()
        program = null
        if (overlayTextureId >= 0) {
            GlUtil.deleteTexture(overlayTextureId)
            overlayTextureId = -1
        }
    }
}

private const val VERTEX_SHADER = """#version 300 es
in vec2 aPosition;
out vec2 vTex;
void main() {
  gl_Position = vec4(aPosition, 0.0, 1.0);
  vTex = (aPosition + 1.0) * 0.5;
}
"""

private const val FRAGMENT_SHADER = """#version 300 es
precision highp float;
uniform sampler2D image;
uniform sampler2D overlay;
uniform vec2 resolution;
uniform vec2 center;
uniform vec2 halfSize;
uniform float radius;
uniform float layoutScale;
uniform float refraction;
uniform float thickness;
uniform float dispersion;
uniform float blurRadius;
uniform float tint;
uniform float temperature;
uniform float brightness;
uniform float contrast;
uniform float saturation;
uniform float bevelWidth;
uniform float rimStrength;
uniform float shadowOpacity;
uniform float outlineStrength;
in vec2 vTex;

float roundedRectSdf(vec2 point, vec2 shapeCenter, vec2 shapeHalfSize, float shapeRadius) {
  vec2 q = abs(point - shapeCenter) - shapeHalfSize + shapeRadius;
  return length(max(q, vec2(0.0))) + min(max(q.x, q.y), 0.0) - shapeRadius;
}

float circleMap(float x) {
  float t = clamp(x, 0.0, 1.0);
  return 1.0 - sqrt(max(0.0, 1.0 - t * t));
}

vec4 sampleGlass(vec2 uv, float blur) {
  if (blur < 0.5) return texture(image, uv);
  vec4 sum = vec4(0.0);
  float total = 0.0;
  for (int i = 0; i < 12; i++) {
    float fi = float(i);
    float sampleRadius = 2.6 * sqrt((fi + 0.5) / 12.0);
    float angle = fi * 2.399963229728653;
    vec2 offset = vec2(cos(angle), sin(angle)) * sampleRadius;
    float weight = exp(-0.5 * dot(offset, offset));
    sum += texture(image, uv + (offset * blur) / resolution) * weight;
    total += weight;
  }
  return sum / total;
}

vec3 colorControls(vec3 color) {
  color = (color - 0.5) * contrast + 0.5 + brightness;
  float luminance = dot(color, vec3(0.2126, 0.7152, 0.0722));
  return mix(vec3(luminance), color, saturation);
}

out vec4 outColor;
void main() {
  vec2 pixel = vec2(vTex.x, 1.0 - vTex.y) * resolution;
  vec4 rawImage = texture(image, vTex);
  float limitedRadius = min(radius, halfSize.y);
  float sd = roundedRectSdf(pixel, center, halfSize, limitedRadius);
  float pixelScale = layoutScale;
  float aa = max(0.65, 0.75);

  if (sd > 46.0 * pixelScale) {
    outColor = vec4(rawImage.rgb, 1.0);
    return;
  }

  float shadowOffsetY = mix(7.5, 3.5, 0.0) * pixelScale;
  float casterSd = roundedRectSdf(
      pixel - vec2(0.0, shadowOffsetY), center, halfSize, limitedRadius);
  float shadow = 1.0 - smoothstep(-9.0 * pixelScale, 21.0 * pixelScale, casterSd);
  float outsideMask = smoothstep(0.0, 3.0 * pixelScale, sd);
  vec3 background = mix(rawImage.rgb, rawImage.rgb * 0.5, shadow * shadowOpacity * outsideMask);

  float epsilon = max(1.0, pixelScale);
  float dx = roundedRectSdf(pixel + vec2(epsilon, 0.0), center, halfSize, limitedRadius) -
      roundedRectSdf(pixel - vec2(epsilon, 0.0), center, halfSize, limitedRadius);
  float dy = roundedRectSdf(pixel + vec2(0.0, epsilon), center, halfSize, limitedRadius) -
      roundedRectSdf(pixel - vec2(0.0, epsilon), center, halfSize, limitedRadius);
  vec2 gradient = vec2(dx, dy);
  float gradientLength = length(gradient);
  if (gradientLength > 0.0001) gradient /= gradientLength;

  float depth = max(-sd, 0.0);
  float refractionHeight = max(halfSize.y * thickness, pixelScale);
  float edge = 1.0 - clamp(depth / refractionHeight, 0.0, 1.0);
  float lens = circleMap(edge) * refraction;
  vec2 gradientUv = vec2(gradient.x, -gradient.y) / resolution;
  vec2 sampleUv = vTex + gradientUv * lens;

  vec3 color = sampleGlass(sampleUv, blurRadius).rgb;
  if (dispersion > 0.05) {
    float amount = dispersion;
    float medialBand = max(6.0, halfSize.y * 0.12);
    float medialFade = smoothstep(0.0, medialBand, abs(pixel.y - center.y));
    amount *= medialFade;
    vec3 redSample = sampleGlass(sampleUv + gradientUv * amount, blurRadius * 0.72).rgb;
    vec3 blueSample = sampleGlass(sampleUv - gradientUv * amount, blurRadius * 0.72).rgb;
    color = vec3(redSample.r, color.g, blueSample.b);
  }

  color = colorControls(color);
  vec3 tintColor = vec3(0.99, 1.0, 1.0);
  tintColor = mix(tintColor, vec3(1.0, 0.9, 0.78), max(-temperature, 0.0));
  tintColor = mix(tintColor, vec3(0.78, 0.91, 1.0), max(temperature, 0.0));
  color = mix(color, tintColor, tint);

  float effectiveBevelWidth = max(bevelWidth, pixelScale);
  float rim = pow(1.0 - clamp(depth / effectiveBevelWidth, 0.0, 1.0), 2.1);
  vec2 lightDirection = normalize(vec2(-0.48, -0.88));
  float directional = clamp(dot(gradient, lightDirection) * 0.5 + 0.5, 0.0, 1.0);
  color += rim * rimStrength * (0.025 + 0.19 * directional);
  color += rim * rim * rimStrength * vec3(0.01, 0.025, 0.035);
  color *= 1.0 - rim * rimStrength * 0.1 * (1.0 - directional);

  float coverage = 1.0 - smoothstep(-aa, aa, sd);
  vec3 finalColor = mix(background, color, coverage);
  float outline = 1.0 - smoothstep(0.0, 1.5 * pixelScale, abs(sd));
  finalColor += outline * outlineStrength;

  vec2 overlayUv = vec2(vTex.x, 1.0 - vTex.y);
  vec4 overlaySample = texture(overlay, overlayUv);
  finalColor = finalColor * (1.0 - overlaySample.a) + overlaySample.rgb;
  outColor = vec4(finalColor, 1.0);
}
"""
