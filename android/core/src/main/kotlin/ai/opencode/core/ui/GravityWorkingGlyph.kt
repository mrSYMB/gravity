@file:Suppress("unused")

package ai.opencode.core.ui

import android.graphics.RuntimeShader
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Single-pass analytical AGSL fragment shader for Gravity's Prism Wave dot-matrix glyph.
 *
 * Works at any scale:
 * - Compact (~20 dp beside "Working"): 11x7 pixel-snapped LED matrix
 * - Medium (~72-96 dp on Empty / Connecting screens): 21x13 LED matrix
 *
 * Animation (Variant B): the inverted Prism Wave crest stays recognizably stable while a
 * soft luminous pulse glides smoothly left-to-right along the curve with phosphor afterglow.
 */
private const val GRAVITY_PRISM_WAVE_SHADER = """
uniform float4 grid;   // pitch (px), cols, rows, scale (px/dp)
uniform float4 origin; // originX (px), originY (px), radiusX (px), radiusY (px)
uniform float4 state;  // phase (0..1), isDark (0/1), showUnlit (0/1), animated (0/1)

float smooth01(float e0, float e1, float x) {
  float t = clamp((x - e0) / (e1 - e0), 0.0, 1.0);
  return t * t * (3.0 - 2.0 * t);
}

// Inverted Prism Wave spectrum: warm coral-gold base -> cyan/teal -> electric blue apex
float3 prismPalette(float t, bool dark) {
  float u = clamp(t, 0.0, 1.0);
  float3 c0 = dark ? float3(0.94, 0.44, 0.36) : float3(0.84, 0.24, 0.18);
  float3 c1 = dark ? float3(0.98, 0.76, 0.30) : float3(0.86, 0.52, 0.06);
  float3 c2 = dark ? float3(0.24, 0.84, 0.86) : float3(0.04, 0.56, 0.62);
  float3 c3 = dark ? float3(0.44, 0.68, 1.00) : float3(0.14, 0.44, 0.90);
  if (u < 0.34) return mix(c0, c1, smooth01(0.0, 0.34, u));
  if (u < 0.68) return mix(c1, c2, smooth01(0.34, 0.68, u));
  return mix(c2, c3, smooth01(0.68, 1.0, u));
}

// Crest of the traveling Prism Wave: a Gaussian peak with a sine ripple driven by phase.
float waveCrest(float nx, float phase) {
  float peak = 0.30 - 0.72 * exp(-pow(nx / 0.45, 2.0));
  float ripple = 0.24 * sin(4.6 * nx + phase * 6.2831853) * exp(-pow(nx / 0.95, 2.0));
  return peak + ripple;
}

// Distance from normalized grid cell (nx, ny) to the moving Prism Wave curve
float waveDistance(float nx, float ny, float phase) {
  float minD2 = 1e6;
  const int SAMPLES = 22;
  float prevX = -1.0;
  float prevY = waveCrest(prevX, phase);
  for (int i = 1; i <= SAMPLES; i++) {
    float curX = -1.0 + 2.0 * (float(i) / float(SAMPLES));
    float curY = waveCrest(curX, phase);
    float2 ba = float2(curX - prevX, curY - prevY);
    float2 pa = float2(nx - prevX, ny - prevY);
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1e-5), 0.0, 1.0);
    float2 diff = pa - ba * h;
    minD2 = min(minD2, dot(diff, diff));
    prevX = curX;
    prevY = curY;
  }
  return sqrt(minD2);
}

half4 main(float2 position) {
  float pitch = grid.x;
  float cols = grid.y;
  float rows = grid.z;
  float sc = max(grid.w, 1.0);
  float2 o = origin.xy;
  bool dark = state.y > 0.5;
  bool showUnlit = state.z > 0.5;
  bool animated = state.w > 0.5;

  float2 g = (position - o) / pitch;
  float2 baseCell = floor(g);
  if (baseCell.x < -1.0 || baseCell.y < -1.0 || baseCell.x > cols || baseCell.y > rows) {
    return half4(0.0);
  }

  float halfPx = 0.55;
  float phase = state.x; // 0..1
  float pulseActive = (animated && phase <= 0.80) ? 1.0 : 0.0;
  float px = -1.35 + 2.70 * (phase / 0.80);

  float3 premul = float3(0.0);
  float alphaAcc = 0.0;

  for (int dj = -1; dj <= 1; dj++) {
    for (int di = -1; di <= 1; di++) {
      float cx = baseCell.x + float(di);
      float cy = baseCell.y + float(dj);
      if (cx < 0.0 || cy < 0.0 || cx >= cols || cy >= rows) continue;

      float2 ctr = o + (float2(cx, cy) + 0.5) * pitch;
      float d = length(position - ctr);
      if (d > pitch * 1.15 + halfPx) continue;

      // Normalized [-1, 1] lattice coordinates
      float nx = (cx - (cols - 1.0) * 0.5) / max((cols - 1.0) * 0.5, 1.0);
      float ny = (cy - (rows - 1.0) * 0.5) / max((rows - 1.0) * 0.5, 1.0);
      float nr = length(float2(nx * 0.88, ny * 0.92));

      float dWave = waveDistance(nx, ny, phase);
      // Slightly broader stroke on compact grids so micro-glyph stays crisp
      float strokeW = cols <= 13.0 ? 0.21 : 0.14;
      float beam = exp(-pow(dWave / strokeW, 2.2));

      float yCrest = waveCrest(nx, phase);
      float below = ny - yCrest;
      float trail = below > 0.0 ? 0.30 * exp(-pow((below - 0.20) / 0.22, 2.0)) : 0.0;

      // Traveling glow pulse (Variant B)
      float dx = nx - px;
      float pulse = 0.0;
      if (pulseActive > 0.5) {
        pulse = dx >= 0.0 ? exp(-pow(dx / 0.22, 2.0)) : exp(-pow(-dx / 0.38, 2.0));
      }

      float restLevel = animated ? 0.72 : 0.92;
      float edgeMask = 1.0 - 0.35 * smooth01(0.75, 1.08, abs(nx));
      float P = clamp(max(beam * (restLevel + 0.36 * pulse), trail * (0.72 + 0.45 * pulse)) * edgeMask, 0.0, 1.0);
      float fresh = clamp(beam * (animated ? (0.58 + 0.42 * pulse) : 0.90), 0.0, 1.0);

      float floorA = showUnlit ? (dark ? 0.065 : 0.085) * (1.0 - 0.75 * smooth01(0.45, 1.05, nr)) : 0.0;
      float topA = dark ? 0.98 : 0.96;
      float pClamped = max(P, 1e-5);
      float dotAlpha = floorA + (topA - floorA) * pow(pClamped, (dark ? 0.85 : 0.78) * mix(1.35, 1.0, fresh));
      if (dotAlpha <= 0.005) continue;

      float shrink = 1.0 + ((0.84 + 0.16 * fresh) - 1.0) * smooth01(0.03, 0.20, P);
      float dotR = (0.24 + 0.20 * pow(pClamped, 0.58)) * shrink * pitch;

      float tPrism = clamp((0.32 - ny) / 0.82, 0.0, 1.0);
      float3 baseCol = prismPalette(tPrism, dark);
      float3 coreCol = dark ? float3(0.97, 0.99, 1.00) : float3(0.08, 0.14, 0.28);
      float coreT = clamp(P * P * 1.10, 0.0, dark ? 0.90 : 0.45) * (0.30 + 0.70 * fresh);
      float3 rgb = mix(baseCol, coreCol, coreT);
      if (dark && pulse > 0.01) {
        rgb = mix(rgb, coreCol, 0.22 * pulse);
      }

      // Soft LED bloom on dark surfaces
      if (dark && P > 0.05) {
        float haloPeak = (0.24 + 0.16 * pulse) * P * P;
        float haloR = dotR * 2.3;
        if (d <= haloR + halfPx) {
          float outerCov = clamp((haloR - d) + 0.5, 0.0, 1.0);
          float hA = haloPeak * exp(-max(d - dotR, 0.0) / (0.20 * pitch)) * outerCov;
          premul = premul * (1.0 - hA) + rgb * hA;
          alphaAcc = alphaAcc * (1.0 - hA) + hA;
        }
      }

      if (d <= dotR + halfPx) {
        float cov = clamp((dotR - d) + 0.5, 0.0, 1.0);
        float a = dotAlpha * cov;
        premul = premul * (1.0 - a) + rgb * a;
        alphaAcc = alphaAcc * (1.0 - a) + a;
      }
    }
  }

  return half4(half3(premul), half(alphaAcc));
}
"""

/**
 * Compact 20 dp Working indicator glyph (11x7 pixel-snapped Prism Wave with slow traveling pulse).
 * Drop-in replacement for the spinning/antigravity icon next to "Working".
 */
@Composable
fun GravityWorkingGlyph(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    isAnimated: Boolean = true,
    isDark: Boolean = isSystemInDarkTheme(),
) {
    GravityPrismGlyph(
        modifier = modifier.size(size),
        isAnimated = isAnimated,
        isDark = isDark,
        showUnlitGrid = true,
        periodSeconds = 4.8f,
    )
}

/**
 * Scalable Gravity Prism Wave LED glyph on AGSL RuntimeShader (API 33+).
 * Automatically chooses grid density based on physical size:
 * - <= 28 dp: 11x7 (crisp beside "Working")
 * - 29..56 dp: 17x11
 * - > 56 dp: 21x13 (Connecting / Empty state centerpiece)
 *
 * Automatically pauses outside RESUMED lifecycle and switches to a calm static mark when
 * system Reduce Motion (ANIMATOR_DURATION_SCALE == 0) is enabled.
 */
@Composable
fun GravityPrismGlyph(
    modifier: Modifier = Modifier,
    isAnimated: Boolean = true,
    isDark: Boolean = isSystemInDarkTheme(),
    showUnlitGrid: Boolean = true,
    periodSeconds: Float = 5.4f,
) {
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

    val shader = remember { RuntimeShader(GRAVITY_PRISM_WAVE_SHADER) }
    val brush = remember(shader) { ShaderBrush(shader) }
    val density = LocalDensity.current.density

    var pixelSize by remember { mutableIntStateOf(0) }
    var phase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(shouldAnimate, periodSeconds) {
        if (!shouldAnimate) {
            phase = 0f
            return@LaunchedEffect
        }
        var startNanos = -1L
        val periodNanos = (max(periodSeconds, 0.5f) * 1_000_000_000.0)
        while (true) {
            val now = withFrameNanos { it }
            if (startNanos < 0L) startNanos = now
            val elapsed = (now - startNanos).toDouble()
            phase = ((elapsed % periodNanos) / periodNanos).toFloat()
        }
    }

    Canvas(
        modifier = modifier
            .clearAndSetSemantics { }
            .onSizeChanged { s -> pixelSize = minOf(s.width, s.height) },
    ) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f || pixelSize <= 0) return@Canvas

        val dpWidth = w / max(density, 1f)
        val (cols, rows) = when {
            dpWidth <= 28f -> 11 to 7
            dpWidth <= 56f -> 17 to 11
            else -> 21 to 13
        }

        // Snap dot pitch to whole device pixels so micro-grids never shimmer or alias
        val pitch = max(2f, (minOf(w, h) * 0.92f / cols).roundToInt().toFloat())
        val gridW = cols * pitch
        val gridH = rows * pitch
        val ox = floor((w - gridW) * 0.5f)
        val oy = floor((h - gridH) * 0.5f)

        shader.setFloatUniform("grid", pitch, cols.toFloat(), rows.toFloat(), density)
        shader.setFloatUniform("origin", ox, oy, gridW * 0.5f, gridH * 0.5f)
        shader.setFloatUniform(
            "state",
            phase,
            if (isDark) 1f else 0f,
            if (showUnlitGrid) 1f else 0f,
            if (shouldAnimate) 1f else 0f,
        )

        drawRect(brush = brush)
    }
}
