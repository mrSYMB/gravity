@file:Suppress("unused")

package ai.opencode.core.ui

import android.graphics.RuntimeShader
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * 1) Miniature rounded square of the 100% original Gemini `<luma-veil-loader>` (`Dark DVi`) shader
 * tuned to the user's exact JSON parameters:
 *   sizeDp = 20, cornerRadiusPct = 28, speed = 0.4, dotSize = 150, dotSpacing = 0.6,
 *   rgbShift = 5, veilDepth = 0.70, particlesVis = 0.70, rimAlpha = 0.10.
 *
 * Uses the exact 3-wave diagonal choreography (143.9°, 225° reversed, 45°, 7.5s loop).
 */
private const val GRAVITY_ORIGINAL_LUMA_VEIL_SQUARE_AGSL = """
uniform float2 resolution;
uniform float4 timing;    // x = clock, y = isDark (0/1), z = unused, w = unused
uniform float4 wDir0;     // xy = dir, zw = asymDir for live wave 0
uniform float4 wPre0;     // x = phaseVal, y = intensity * env, z = bw, w = edgeHug
uniform float4 wDir1;     // xy = dir, zw = asymDir for live wave 1
uniform float4 wPre1;     // x = phaseVal, y = intensity * env, z = bw, w = edgeHug

const float MODE_PHASE_PER_Q = 1.2987;

float sdRoundedBox(float2 p, float2 b, float r) {
  float2 q = abs(p) - b + r;
  return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

float hash12(float2 p) {
  float3 p3 = fract(float3(p.x, p.y, p.x) * 0.1031);
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.x + p3.y) * p3.z);
}

float valueNoise(float2 p) {
  float2 i = floor(p);
  float2 f = fract(p);
  float2 u = f * f * (3.0 - 2.0 * f);
  float a = hash12(i);
  float b = hash12(i + float2(1.0, 0.0));
  float c = hash12(i + float2(0.0, 1.0));
  float d = hash12(i + float2(1.0, 1.0));
  return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float evalDiagonalWave(float2 qEval, float2 q, float dNorm, float4 dir, float4 pre, float warpShift) {
  float waveEnv = pre.y;
  if (waveEnv <= 0.001) return 0.0;

  float dIn = max(0.0, -dNorm);
  float invEdgeW = 1.0 / 0.145;
  float ef = exp(-pow(dIn * invEdgeW, 1.68));
  float ex = exp(-pow(max(0.0, 1.0 - abs(qEval.x)) * invEdgeW, 1.68));
  float ey = exp(-pow(max(0.0, 1.0 - abs(qEval.y)) * invEdgeW, 1.68));
  float cornerScale = 0.72; // iVi(1, 0.45, borderRadius/186)
  float edgeField = ef + (0.56 * cornerScale) * ex * ey;

  float uProj = dot(qEval, dir.xy);
  float asymProj = dot(qEval, dir.zw);
  float asymWeight = clamp(1.0 + 0.85 * asymProj, 0.0, 2.5);
  float phiSec = (1.9082 + MODE_PHASE_PER_Q * uProj) - edgeField * pre.w * asymWeight;

  float lateral = ((pre.x - phiSec) / MODE_PHASE_PER_Q) + warpShift;
  float latSq = lateral * lateral;
  float bw = max(0.16, pre.z);
  float bwWide = bw * 1.65;
  float coreCloud = exp(-0.5 * latSq / (bw * bw + 0.0005));
  float wideFold = exp(-0.5 * latSq / (bwWide * bwWide + 0.0005)) * 0.20;
  float band = clamp(coreCloud * 0.88 + wideFold, 0.0, 1.0);
  float cornerHug = smoothstep(-0.32, 0.02, dNorm) * (0.36 * 0.38) * smoothstep(0.08, 0.68, band);
  return clamp(band * 0.90 + cornerHug, 0.0, 1.0) * waveEnv;
}

float evalVeilShade(float2 q, float radiusRatio, float clock) {
  float dNorm = sdRoundedBox(q, float2(1.0), radiusRatio);
  if (dNorm > 0.14) return 0.0;

  // Original Google veilWander = 1.0 organic drift warp
  float2 wPos = q * 1.12 + float2(clock * 0.14, -clock * 0.11);
  float wx = valueNoise(wPos + float2(1.7, 3.1)) - 0.5;
  float wy = valueNoise(wPos + float2(8.3, 4.9)) - 0.5;
  float2 qEval = q + float2(wx, wy) * 0.42;
  float dNormWarped = sdRoundedBox(qEval, float2(1.0), radiusRatio);
  float warpShift = (wx - wy * 0.62) * 0.48;

  float s0 = evalDiagonalWave(qEval, q, dNormWarped, wDir0, wPre0, warpShift);
  float s1 = evalDiagonalWave(qEval, q, dNormWarped, wDir1, wPre1, -warpShift * 0.85);
  float totalW = wPre0.y + wPre1.y;
  return (totalW > 0.001) ? clamp((s0 + s1) / max(1.0, totalW * 0.86), 0.0, 1.0) : 0.0;
}

float honeycombDot(float2 target, float2 centerOrigin, float spacing, float innerR, float outerR) {
  const float cA = -0.70710678;
  const float sA = 0.70710678;
  float2 rel = target - centerOrigin;
  float2 p = float2(cA * rel.x + sA * rel.y, -sA * rel.x + cA * rel.y);

  float row = floor(p.y / spacing + 0.5);
  float isEven = 1.0 - fract(row * 0.5) * 2.0;
  float offX = isEven * spacing * 0.5;
  float col = floor((p.x - offX) / spacing + 0.5);

  float2 ctr = float2(col * spacing + offX, row * spacing);
  float d = length(p - ctr);
  return (d <= innerR) ? 1.0 : smoothstep(outerR, innerR, d);
}

half4 main(float2 fragCoord) {
  float2 res = max(resolution, float2(4.0));
  float side = min(res.x, res.y);
  float halfSide = max(side * 0.5, 2.0);
  float2 center = res * 0.5;
  float clock = timing.x;
  bool dark = timing.y > 0.5;

  // Exact cornerRadiusPct = 28%
  float radiusPx = side * 0.28;
  float dEdge = sdRoundedBox(fragCoord - center, float2(halfSide), radiusPx);
  float alphaMask = 1.0 - smoothstep(-1.0, 0.75, dEdge);
  if (alphaMask <= 0.002) return half4(0.0);

  // Flip Y to match WebGL2 bottom-up coordinates inside the square
  float2 q = float2((fragCoord.x - center.x) / halfSide, -(fragCoord.y - center.y) / halfSide);
  float radiusRatio = clamp(radiusPx / halfSide, 0.0, 0.98);

  float veilShade = evalVeilShade(q, radiusRatio, clock);

  // Exact Dark DVi velvet base (#0a0a0a) and user's veilDepth = 0.70
  float3 insideBase = dark ? float3(10.0 / 255.0) : float3(0.95, 0.96, 0.98);
  float3 veilTint = dark ? float3(1.0) : float3(0.10, 0.14, 0.22);
  float depth = 0.70;
  float3 signedDelta = veilTint - insideBase;
  float absMax = max(abs(signedDelta.r), max(abs(signedDelta.g), abs(signedDelta.b)));
  float3 deltaDir = (absMax > 0.0001) ? (signedDelta / absMax) : float3(0.0);
  float3 insideCol = clamp(insideBase + deltaDir * (veilShade * depth), 0.0, 1.0);

  // Subtle 24fps film grain matching original (grainStrength = 0.02)
  if (veilShade > 0.02) {
    float g = hash12(fragCoord + float2(floor(clock * 24.0) * 1.37, 0.0)) - 0.5;
    insideCol = clamp(insideCol + float3(g * 0.024 * veilShade), 0.0, 1.0);
  }

  // User's dense mini-square honeycomb lattice (dotSize=150, dotSpacing=0.6)
  float spacing = max(2.2, side / 13.0);
  float dotRadius = spacing * 0.40;
  float innerRadius = dotRadius * 0.55;
  float outerRadius = max(dotRadius * 1.15, innerRadius + 0.85);

  // User's vertical RGB prism shift (rgbShift = 5 at 90°)
  float2 rgbShift = float2(0.0, spacing * 0.30);
  float matte = smoothstep(0.0, 0.91, clamp(veilShade * 1.55, 0.0, 1.0));
  float vMask = 0.70 * matte; // particlesVis = 0.70

  float wR = honeycombDot(fragCoord - rgbShift, center, spacing, innerRadius, outerRadius) * vMask;
  float wG = honeycombDot(fragCoord, center, spacing, innerRadius, outerRadius) * vMask;
  float wB = honeycombDot(fragCoord + rgbShift, center, spacing, innerRadius, outerRadius) * vMask;

  float3 pWeights = float3(wR, wG, wB);
  float pAvg = (wR + wG + wB) * 0.3333333;
  float3 pChroma = float3(wR - pAvg, wG - pAvg, wB - pAvg);

  float bgLum = dot(insideCol, float3(0.299, 0.587, 0.114));
  float3 blendedDots;
  float loaderPrism;
  if (dark) {
    blendedDots = clamp(insideCol + float3(1.0), 0.0, 1.0);
    loaderPrism = max(smoothstep(0.42, 0.90, bgLum), smoothstep(0.08, 0.48, bgLum)) * 0.44 * 1.18;
  } else {
    blendedDots = mix(insideCol, float3(0.06, 0.10, 0.18), 0.72);
    loaderPrism = (1.0 - smoothstep(0.08, 0.52, bgLum)) * 0.40 * 1.15;
  }

  float3 rgb = clamp(mix(insideCol, blendedDots, pWeights) + pChroma * loaderPrism, 0.0, 1.0);

  // User's crisp subtle hairline rim (rimAlpha = 0.10)
  float rimBand = exp(-pow((dEdge + 0.9) / 0.95, 2.0));
  if (dark) {
    rgb = clamp(rgb + float3(0.10 * rimBand), 0.0, 1.0);
  } else {
    rgb = clamp(rgb - float3(0.12 * rimBand), 0.0, 1.0);
  }

  float dither = (hash12(fragCoord) + hash12(fragCoord + float2(17.0, 31.0)) - 1.0) / 255.0;
  rgb = clamp(rgb + float3(dither), 0.0, 1.0);

  return half4(half3(rgb * alphaMask), half(alphaMask));
}
"""

/**
 * 2) Full-detail `1 · Rising Arch` (`Dark DVi`) card mark for Welcome / Onboarding screens,
 * updated with the user's exact JSON curve parameters (`archAmp=0.72, archSharp=4.0, bandWidth=0.41`).
 */
private const val GRAVITY_LUMA_VEIL_CARD_AGSL = """
uniform float2 resolution;
uniform float4 timing;   // x = clock, y = isDark (0/1), z = unused, w = unused
uniform float4 waveA;    // x = phase0, y = env0, z = turbDrift0, w = phase1
uniform float4 waveB;    // x = env1, y = turbDrift1, z = active (0..1), w = unused

const float MODE_PHASE_PER_Q = 1.2987;

float sdRoundedBox(float2 p, float2 b, float r) {
  float2 q = abs(p) - b + r;
  return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

float hash12(float2 p) {
  float3 p3 = fract(float3(p.x, p.y, p.x) * 0.1031);
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.x + p3.y) * p3.z);
}

float valueNoise(float2 p) {
  float2 i = floor(p);
  float2 f = fract(p);
  float2 u = f * f * (3.0 - 2.0 * f);
  float a = hash12(i);
  float b = hash12(i + float2(1.0, 0.0));
  float c = hash12(i + float2(0.0, 1.0));
  float d = hash12(i + float2(1.0, 1.0));
  return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float evalWaveBand(float phiSec, float wavePhase, float waveEnv, float dNorm, float warpShift) {
  if (waveEnv <= 0.001) return 0.0;
  float lateral = ((wavePhase - phiSec) / MODE_PHASE_PER_Q) + warpShift;
  float latSq = lateral * lateral;
  // User's bandWidth = 0.41, veilSoftness = 0.92
  float bw = 0.41 * 0.92 * 0.68;
  float bwWide = bw * 1.65;
  float coreCloud = exp(-0.5 * latSq / (bw * bw + 0.0005));
  float wideFold = exp(-0.5 * latSq / (bwWide * bwWide + 0.0005)) * 0.20;
  float band = clamp(coreCloud * 0.88 + wideFold, 0.0, 1.0);
  float cornerHug = smoothstep(-0.32, 0.02, dNorm) * 0.0912 * smoothstep(0.08, 0.68, band);
  return clamp(band * 0.90 + cornerHug, 0.0, 1.0) * waveEnv;
}

float evalVeilAt(float2 pos, float2 res, float radiusPx, float clock) {
  float hs = min(max(res.x * 0.5, 2.0), max(res.y * 0.5, 2.0));
  float2 halfBox = float2(hs);
  float2 q = (pos - res * 0.5) / halfBox;
  float radiusRatio = clamp(radiusPx / max(hs, 2.0), 0.0, 0.98);
  float dNorm = sdRoundedBox(q, float2(1.0), radiusRatio);
  if (dNorm > 0.14) return 0.0;

  float2 qArch = q * 1.06 + float2(0.0, -0.03);
  float2 wPos = qArch * 1.25 + float2(clock * 0.06, -clock * 0.05);
  float wx = valueNoise(wPos + float2(1.7, 3.1)) - 0.5;
  float wy = valueNoise(wPos + float2(8.3, 4.9)) - 0.5;
  float2 qEval = qArch + float2(wx, wy) * 0.16;

  float dIn = max(0.0, -sdRoundedBox(qEval, float2(1.0), radiusRatio));
  float invEdgeW = 1.0 / 0.145;
  float ef = exp(-pow(dIn * invEdgeW, 1.68));
  float ex = exp(-pow(max(0.0, 1.0 - abs(qEval.x)) * invEdgeW, 1.68));
  float ey = exp(-pow(max(0.0, 1.0 - abs(qEval.y)) * invEdgeW, 1.68));
  float edgeField = ef + 0.2275 * ex * ey;

  // User's archAmp = 0.72, archSharp = 4.0
  float bell = exp(-qEval.x * qEval.x * 4.0);
  float archOffset = 0.72 * (bell - 0.36);
  float uProj = -(qEval.y + archOffset);

  float asymProj = dot(qEval, float2(-0.70710678, -0.70710678));
  float asymWeight = clamp(1.0 + 0.40 * asymProj, 0.0, 2.5);
  float phiSec = (1.9082 + MODE_PHASE_PER_Q * uProj) - edgeField * 0.24 * asymWeight;
  float warpShift = (wx - wy * 0.62) * 0.16;

  float s0 = evalWaveBand(phiSec, waveA.x, waveA.y, dNorm, warpShift);
  float s1 = evalWaveBand(phiSec, waveA.w, waveB.x, dNorm, -warpShift * 0.85);
  float totalW = waveA.y + waveB.x;
  float shade = (totalW > 0.001) ? clamp((s0 + s1) / max(1.0, totalW * 0.86), 0.0, 1.0) : 0.0;
  return clamp(shade, 0.0, 1.0);
}

float honeycombDot(float2 target, float2 centerOrigin, float spacing, float innerR, float outerR) {
  const float cA = -0.70710678;
  const float sA = 0.70710678;
  float2 rel = target - centerOrigin;
  float2 p = float2(cA * rel.x + sA * rel.y, -sA * rel.x + cA * rel.y);

  float row = floor(p.y / spacing + 0.5);
  float isEven = 1.0 - fract(row * 0.5) * 2.0;
  float offX = isEven * spacing * 0.5;
  float col = floor((p.x - offX) / spacing + 0.5);

  float2 ctr = float2(col * spacing + offX, row * spacing);
  float d = length(p - ctr);
  return (d <= innerR) ? 1.0 : smoothstep(outerR, innerR, d);
}

half4 main(float2 fragCoord) {
  float2 res = max(resolution, float2(4.0));
  float minDim = min(res.x, res.y);
  float clock = timing.x;
  bool dark = timing.y > 0.5;
  float actAmt = waveB.z;

  float2 halfBox = res * 0.5;
  float radiusPx = minDim * 0.24;
  float featherPx = minDim * 0.14;

  float2 center = res * 0.5;
  float dEdge = sdRoundedBox(fragCoord - center, halfBox, radiusPx);
  float alphaMask = 1.0 - smoothstep(-featherPx, 0.5, dEdge);
  if (alphaMask <= 0.001) return half4(0.0);

  float3 insideBase = dark ? float3(10.0 / 255.0) : float3(0.92, 0.93, 0.96);
  float3 veilTint = dark ? float3(1.0) : float3(0.10, 0.16, 0.28);

  float veilShade = evalVeilAt(fragCoord, res, radiusPx, clock) * actAmt;
  float depth = 0.45;
  float3 signedDelta = veilTint - insideBase;
  float absMax = max(abs(signedDelta.r), max(abs(signedDelta.g), abs(signedDelta.b)));
  float3 deltaDir = (absMax > 0.0001) ? (signedDelta / absMax) : float3(0.0);
  float3 insideCol = clamp(insideBase + deltaDir * (veilShade * depth), 0.0, 1.0);

  if (veilShade > 0.02) {
    float g = hash12(fragCoord + float2(floor(clock * 16.0) * 1.37, 0.0)) - 0.5;
    insideCol = clamp(insideCol + float3(g * 0.022 * veilShade), 0.0, 1.0);
  }

  float spacing = max(2.2, minDim / 26.0);
  float dotRadius = spacing * 0.30;
  float innerRadius = dotRadius * 0.55;
  float outerRadius = max(dotRadius * 1.15, innerRadius + 0.9);

  // Strong prism split matching user's rgbShift = 14
  float shiftMag = spacing * 0.38;
  float2 rgbShift = float2(0.0, shiftMag);
  float matte = smoothstep(0.0, 0.91, clamp(veilShade * 1.55, 0.0, 1.0));
  float vMask = 0.54 * actAmt * matte;

  float wR = honeycombDot(fragCoord - rgbShift, center, spacing, innerRadius, outerRadius) * vMask;
  float wG = honeycombDot(fragCoord, center, spacing, innerRadius, outerRadius) * vMask;
  float wB = honeycombDot(fragCoord + rgbShift, center, spacing, innerRadius, outerRadius) * vMask;

  float3 pWeights = float3(wR, wG, wB);
  float pAvg = (wR + wG + wB) * 0.3333333;
  float3 pChroma = float3(wR - pAvg, wG - pAvg, wB - pAvg);

  float bgLum = dot(insideCol, float3(0.299, 0.587, 0.114));
  float3 blendedDots;
  float loaderPrism;
  if (dark) {
    blendedDots = clamp(insideCol + float3(1.0), 0.0, 1.0);
    loaderPrism = max(smoothstep(0.42, 0.90, bgLum), smoothstep(0.08, 0.48, bgLum)) * 0.44 * 1.18;
  } else {
    blendedDots = mix(insideCol, float3(0.08, 0.14, 0.26), 0.72);
    loaderPrism = (1.0 - smoothstep(0.08, 0.52, bgLum)) * 0.40 * 1.15;
  }

  float3 rgb = clamp(mix(insideCol, blendedDots, pWeights) + pChroma * loaderPrism, 0.0, 1.0);
  float dither = (hash12(fragCoord) + hash12(fragCoord + float2(17.0, 31.0)) - 1.0) / 255.0;
  rgb = clamp(rgb + float3(dither), 0.0, 1.0);

  return half4(half3(rgb * alphaMask), half(alphaMask));
}
"""

private const val WORK_CYCLE = 7.5f
private const val WORK_START_ELAPSED = 1.65f
private const val WORK_BASE_SPEED = 0.40f // user JSON: working.speed = 0.4

private data class DiagonalWaveSpec(
    val angleDeg: Float,
    val dur: Float,
    val startDelay: Float,
    val reverse: Boolean,
    val intensity: Float,
    val bandWidth: Float,
    val edgeHug: Float,
)

private val ORIGINAL_DIAGONAL_WAVES = listOf(
    DiagonalWaveSpec(143.9f, 3.2f, 0.0f, false, 0.92f, 0.45f, 0.45f),
    DiagonalWaveSpec(225.0f, 3.2f, 2.5f, true,  0.88f, 0.44f, 0.45f),
    DiagonalWaveSpec(45.0f,  3.2f, 5.0f, false, 0.88f, 0.44f, 0.45f),
)

private class PackedLiveWave(
    val dx: Float = 0f,
    val dy: Float = 0f,
    val ax: Float = 0f,
    val ay: Float = 0f,
    val phaseVal: Float = 0f,
    val envWeight: Float = 0f,
    val bw: Float = 0.30f,
    val edgeHug: Float = 0.45f,
)

private fun packOriginalDiagonalWaves(clock: Float): Pair<PackedLiveWave, PackedLiveWave> {
    val live = ArrayList<PackedLiveWave>(2)
    val invSqrt2 = 0.70710678f
    val veilSoftness = 0.92f
    for (w in ORIGINAL_DIAGONAL_WAVES) {
        var phaseT = clock - w.startDelay
        phaseT -= WORK_CYCLE * floor(phaseT / WORK_CYCLE)
        if (w.dur < WORK_CYCLE && phaseT > w.dur) continue
        val u = (phaseT / w.dur).coerceIn(0f, 1f)
        val tLocal = u * w.dur
        val fi = (tLocal / 0.55f).coerceIn(0f, 1f)
        val fo = (1f - (tLocal - 2.15f) / 0.95f).coerceIn(0f, 1f)
        val env = fi * fo
        if (env <= 0.0005f) continue
        val rad = w.angleDeg * (PI / 180.0).toFloat()
        val sx = sin(rad)
        val sy = -cos(rad)
        val phaseVal = (if (w.reverse) 1f - u else u) * 3.4095f
        val bw = max(0.16f, w.bandWidth * veilSoftness * 0.68f)
        live += PackedLiveWave(
            dx = sx,
            dy = sy,
            ax = (sx + sy) * invSqrt2,
            ay = (sy - sx) * invSqrt2,
            phaseVal = phaseVal,
            envWeight = w.intensity * env,
            bw = bw,
            edgeHug = w.edgeHug,
        )
        if (live.size == 2) break
    }
    return (live.getOrNull(0) ?: PackedLiveWave()) to (live.getOrNull(1) ?: PackedLiveWave())
}

private const val RISING_CYCLE = 4.8f
private const val RISING_DUR = 3.6f
private const val RISING_PEAK_ELAPSED = 1.32f

private data class RisingWaveState(
    val clock: Float,
    val phase0: Float,
    val env0: Float,
    val drift0: Float,
    val phase1: Float,
    val env1: Float,
    val drift1: Float,
)

private fun computeRisingWaves(elapsed: Float): RisingWaveState {
    val clock = 1.5f * elapsed
    fun one(startDelay: Float, intensity: Float, turbScale: Float): Triple<Float, Float, Float> {
        var t = clock - startDelay
        t -= RISING_CYCLE * floor(t / RISING_CYCLE)
        if (t > RISING_DUR) return Triple(0f, 0f, 0f)
        val u = (t / RISING_DUR).coerceIn(0f, 1f)
        val tLocal = u * RISING_DUR
        val fi = (tLocal / 0.55f).coerceIn(0f, 1f)
        val fo = (1f - (tLocal - 2.35f) / 1.10f).coerceIn(0f, 1f)
        val env = fi * fo * intensity
        val phase = u * 3.10f + 0.35f
        val drift = clock * 0.60f * 0.34f * max(turbScale, 0.35f)
        return Triple(phase, env, drift)
    }
    val (p0, e0, d0) = one(0.0f, 0.96f, 0.28f)
    val (p1, e1, d1) = one(2.4f, 0.88f, 0.30f)
    return RisingWaveState(clock, p0, e0, d0, p1, e1, d1)
}

@Composable
private fun rememberVeilElapsed(isAnimated: Boolean, speed: Float, initial: Float): Float {
    val context = LocalContext.current
    val reduceMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val shouldAnimate = isAnimated && !reduceMotion && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    var elapsed by remember { mutableFloatStateOf(initial) }
    val safeSpeed = speed.coerceIn(0.15f, 3.0f)
    LaunchedEffect(shouldAnimate, safeSpeed) {
        if (!shouldAnimate) {
            elapsed = initial
            return@LaunchedEffect
        }
        var lastNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.06f)
                lastNanos = now
                elapsed += dt * safeSpeed
            }
        }
    }
    return elapsed
}

/**
 * Miniature rounded square of the 100% original Gemini `<luma-veil-loader>` (`Dark DVi`) shader.
 * Matches user's chosen tuner parameters: 20dp, 28% radius, speed 0.4×, dotSize 150, dotSpacing 0.6,
 * rgbShift 5, veilDepth 0.70, particlesVis 0.70, rimAlpha 0.10.
 */
@Composable
fun GravityLumaVeilWorkingSquare(
    modifier: Modifier = Modifier,
    isAnimated: Boolean = true,
    isDark: Boolean = isSystemInDarkTheme(),
    speed: Float = 1f,
) {
    val elapsed = rememberVeilElapsed(
        isAnimated = isAnimated,
        speed = WORK_BASE_SPEED * speed.coerceIn(0.4f, 2.5f),
        initial = WORK_START_ELAPSED,
    )

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = remember { runCatching { RuntimeShader(GRAVITY_ORIGINAL_LUMA_VEIL_SQUARE_AGSL) }.getOrNull() }
        val brush = remember(shader) { shader?.let(::ShaderBrush) }
        if (shader != null && brush != null) {
            Canvas(modifier = modifier.clearAndSetSemantics { }) {
                val w = size.width
                val h = size.height
                if (w <= 1f || h <= 1f) return@Canvas
                val clock = 1.5f * elapsed
                val (w0, w1) = packOriginalDiagonalWaves(clock)
                shader.setFloatUniform("resolution", w, h)
                shader.setFloatUniform("timing", clock, if (isDark) 1f else 0f, 0f, 0f)
                shader.setFloatUniform("wDir0", w0.dx, w0.dy, w0.ax, w0.ay)
                shader.setFloatUniform("wPre0", w0.phaseVal, w0.envWeight, w0.bw, w0.edgeHug)
                shader.setFloatUniform("wDir1", w1.dx, w1.dy, w1.ax, w1.ay)
                shader.setFloatUniform("wPre1", w1.phaseVal, w1.envWeight, w1.bw, w1.edgeHug)
                drawRect(brush = brush)
            }
            return
        }
    }

    // API < 33 fallback: rounded #0a0a0a mini-square with subtle diagonal veil glow
    Canvas(modifier = modifier.clearAndSetSemantics { }) {
        val side = min(size.width, size.height)
        val topLeft = Offset((size.width - side) * 0.5f, (size.height - side) * 0.5f)
        val corner = CornerRadius(side * 0.28f, side * 0.28f)
        val bg = if (isDark) Color(0xFF0A0A0A) else Color(0xFFF2F4F8)
        drawRoundRect(color = bg, topLeft = topLeft, size = Size(side, side), cornerRadius = corner)
        val shift = 0.5f + 0.5f * sin(elapsed * 1.4f)
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.45f * (if (isDark) 1f else 0.35f)), Color.Transparent),
                start = Offset(topLeft.x + side * (shift * 0.6f), topLeft.y),
                end = Offset(topLeft.x + side * (0.4f + shift * 0.6f), topLeft.y + side),
            ),
            topLeft = topLeft,
            size = Size(side, side),
            cornerRadius = corner,
        )
        drawRoundRect(
            color = (if (isDark) Color.White else Color.Black).copy(alpha = 0.10f),
            topLeft = topLeft,
            size = Size(side, side),
            cornerRadius = corner,
            style = Stroke(width = 1f),
        )
    }
}

/**
 * Full-detail `1 · Rising Arch` (`Dark DVi`) card mark for Welcome / Onboarding screens (48–160 dp).
 */
@Composable
fun GravityLumaVeilCard(
    modifier: Modifier = Modifier,
    isAnimated: Boolean = true,
    isDark: Boolean = isSystemInDarkTheme(),
    speed: Float = 1f,
) {
    val elapsed = rememberVeilElapsed(isAnimated = isAnimated, speed = speed, initial = RISING_PEAK_ELAPSED)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = remember { runCatching { RuntimeShader(GRAVITY_LUMA_VEIL_CARD_AGSL) }.getOrNull() }
        val brush = remember(shader) { shader?.let(::ShaderBrush) }
        if (shader != null && brush != null) {
            Canvas(modifier = modifier.clearAndSetSemantics { }) {
                val w = size.width
                val h = size.height
                if (w <= 1f || h <= 1f) return@Canvas
                val ws = computeRisingWaves(elapsed)
                shader.setFloatUniform("resolution", w, h)
                shader.setFloatUniform("timing", ws.clock, if (isDark) 1f else 0f, 0f, 0f)
                shader.setFloatUniform("waveA", ws.phase0, ws.env0, ws.drift0, ws.phase1)
                shader.setFloatUniform("waveB", ws.env1, ws.drift1, 1f, 0f)
                drawRect(brush = brush)
            }
            return
        }
    }

    Canvas(modifier = modifier.clearAndSetSemantics { }) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas
        val bg = if (isDark) Color(0xFF0A0A0A) else Color(0xFFEBEEF5)
        val corner = min(w, h) * 0.24f
        drawRoundRect(color = bg, cornerRadius = CornerRadius(corner, corner))
        val pulse = 0.5f + 0.5f * sin(elapsed * 2.1f)
        val path = Path().apply {
            moveTo(w * 0.20f, h * 0.74f)
            cubicTo(w * 0.36f, h * 0.74f, w * 0.42f, h * (0.36f - 0.04f * pulse), w * 0.50f, h * (0.36f - 0.04f * pulse))
            cubicTo(w * 0.58f, h * (0.36f - 0.04f * pulse), w * 0.64f, h * 0.74f, w * 0.80f, h * 0.74f)
        }
        drawPath(
            path = path,
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0x99F87171),
                    Color(0xFFE5E7EB).copy(alpha = 0.85f),
                    Color(0x9960A5FA),
                ),
            ),
            style = Stroke(width = min(w, h) * 0.10f, cap = StrokeCap.Round),
        )
    }
}
