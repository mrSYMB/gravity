package ai.opencode.feature.settings.connection

import ai.opencode.core.motion.rememberReduceMotion
import ai.opencode.core.ui.OpenCodeTheme
import android.graphics.RuntimeShader
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ShaderBrush
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlin.math.exp
import kotlin.math.min

/**
 * Gravity's borderless Hero connection wave for Settings (`ConnectionCard`).
 *
 * Unlike OpenCode's boxed EKG trace, this renders a borderless LED dot-matrix horizon whose
 * physical curve responds to link health:
 * - Connected: full levitating Prism Wave crest in Gravity's warm-to-cool spectrum with a slow
 *   traveling glow pulse.
 * - Slow / Unstable: peak sags under gravity with subtle latency jitter in warm amber-gold.
 * - Reconnecting / Switching: flattens into a searching pearly-white sine scanner.
 * - Offline / Sign-in failed: drops into a quiet muted coral-red baseline.
 *
 * Uses a single-pass analytical AGSL [RuntimeShader] (API 33+) with smooth edge falloff so it
 * dissolves cleanly into the Settings canvas. Stops ticking when hidden or paused; under Reduce
 * Motion draws a single settled frame for the current status.
 */
@Composable
fun GravityConnectionWaveView(
    monitor: ConnectionMonitor,
    isHidden: Boolean,
    modifier: Modifier = Modifier,
) {
    val reduceMotion = rememberReduceMotion()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val isPaused = isHidden || !lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    val isDark = OpenCodeTheme.colors.isDark
    val highContrast = OpenCodeTheme.colors.highContrast
    val renderer = remember { GravityConnectionWaveRenderer() }
    var frameNanos by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isPaused, reduceMotion) {
        if (isPaused || reduceMotion) return@LaunchedEffect
        renderer.resetClock()
        while (true) {
            withFrameNanos { now ->
                frameNanos = now
            }
        }
    }

    Canvas(modifier) {
        val status = monitor.display.status
        if (!reduceMotion) {
            // Read frameNanos inside draw scope so each vsync updates smoothly.
            frameNanos
        }
        renderer.isDark = isDark
        renderer.isStill = reduceMotion
        renderer.highContrast = highContrast
        renderer.draw(this, status)
    }
}

private class GravityConnectionWaveRenderer {
    var isDark = true
    var isStill = false
    var highContrast = false

    private val shader = RuntimeShader(GRAVITY_CONNECTION_HERO_SHADER)
    private val brush = ShaderBrush(shader)

    private var simTime = 0f
    private var lastNanos = -1L

    private var arch = 1f
    private var sine = 0f
    private var drop = 0f
    private var jitter = 0f
    private var wPrism = 1f
    private var wAmber = 0f
    private var wWhite = 0f
    private var wRed = 0f

    fun resetClock() {
        lastNanos = -1L
    }

    fun draw(scope: androidx.compose.ui.graphics.drawscope.DrawScope, status: ConnectionHealth.Status) {
        val width = scope.size.width.toInt()
        val height = scope.size.height.toInt()
        if (width < 1 || height < 1 || scope.density <= 0f) return

        val grid = DotScopeGrid(width, height, scope.density, requestedPitch = 7.4f)
        val nowNanos = System.nanoTime()
        val dt = if (lastNanos < 0L) 0.016f else min(0.05f, (nowNanos - lastNanos) / 1_000_000_000f)
        lastNanos = nowNanos

        val target = targetFor(status)
        if (isStill) {
            arch = target.arch
            sine = target.sine
            drop = target.drop
            jitter = target.jitter
            wPrism = target.wPrism
            wAmber = target.wAmber
            wWhite = target.wWhite
            wRed = target.wRed
            simTime = 1.6f
        } else {
            simTime += dt
            val k = 1f - exp(-dt / 0.28f)
            arch += (target.arch - arch) * k
            sine += (target.sine - sine) * k
            drop += (target.drop - drop) * k
            jitter += (target.jitter - jitter) * k
            wPrism += (target.wPrism - wPrism) * k
            wAmber += (target.wAmber - wAmber) * k
            wWhite += (target.wWhite - wWhite) * k
            wRed += (target.wRed - wRed) * k
        }

        shader.setFloatUniform("grid", grid.pitch, grid.columns.toFloat(), grid.rows.toFloat(), grid.scale)
        shader.setFloatUniform("origin", grid.originX, grid.originY, width.toFloat(), height.toFloat())
        shader.setFloatUniform("motion", simTime, arch, sine, drop)
        shader.setFloatUniform("weights", wPrism, wAmber, wWhite, wRed)
        shader.setFloatUniform(
            "flags",
            if (isDark) 1f else 0f,
            if (highContrast) 1f else 0f,
            jitter,
            if (isStill) 1f else 0f,
        )
        scope.drawRect(brush)
    }

    private data class Target(
        val arch: Float,
        val sine: Float,
        val drop: Float,
        val jitter: Float,
        val wPrism: Float,
        val wAmber: Float,
        val wWhite: Float,
        val wRed: Float,
    )

    private fun targetFor(status: ConnectionHealth.Status): Target = when (status) {
        ConnectionHealth.Status.connected ->
            Target(arch = 1.00f, sine = 0.00f, drop = 0.00f, jitter = 0.00f, wPrism = 1f, wAmber = 0f, wWhite = 0f, wRed = 0f)
        ConnectionHealth.Status.slow, ConnectionHealth.Status.unstable ->
            Target(arch = 0.46f, sine = 0.14f, drop = 0.22f, jitter = 1.00f, wPrism = 0f, wAmber = 1f, wWhite = 0f, wRed = 0f)
        ConnectionHealth.Status.reconnecting, ConnectionHealth.Status.switching ->
            Target(arch = 0.00f, sine = 1.00f, drop = 0.05f, jitter = 0.25f, wPrism = 0f, wAmber = 0f, wWhite = 1f, wRed = 0f)
        ConnectionHealth.Status.offline, ConnectionHealth.Status.signInFailed ->
            Target(arch = 0.00f, sine = 0.00f, drop = 1.00f, jitter = 0.00f, wPrism = 0f, wAmber = 0f, wWhite = 0f, wRed = 1f)
    }
}

private const val GRAVITY_CONNECTION_HERO_SHADER = """
uniform float4 grid;    // pitch (px), cols, rows, scale (px/dp)
uniform float4 origin;  // originX (px), originY (px), width (px), height (px)
uniform float4 motion;  // time (s), arch, sine, drop
uniform float4 weights; // wPrism, wAmber, wWhite, wRed
uniform float4 flags;   // isDark, highContrast, jitter, isStill

float smooth01(float e0, float e1, float x) {
  float t = clamp((x - e0) / (e1 - e0), 0.0, 1.0);
  return t * t * (3.0 - 2.0 * t);
}

float3 prismColor(float t, bool dark) {
  float u = clamp(t, 0.0, 1.0);
  float3 c0 = dark ? float3(0.94, 0.44, 0.36) : float3(0.84, 0.24, 0.18);
  float3 c1 = dark ? float3(0.98, 0.76, 0.30) : float3(0.86, 0.52, 0.06);
  float3 c2 = dark ? float3(0.24, 0.84, 0.86) : float3(0.04, 0.56, 0.62);
  float3 c3 = dark ? float3(0.44, 0.68, 1.00) : float3(0.14, 0.44, 0.90);
  if (u < 0.34) return mix(c0, c1, smooth01(0.0, 0.34, u));
  if (u < 0.68) return mix(c1, c2, smooth01(0.34, 0.68, u));
  return mix(c2, c3, smooth01(0.68, 1.0, u));
}

float evalCurveY(float nx, float time, float arch, float sine, float drop, float jitter) {
  float breath = 0.04 * sin(time * 1.4);
  float nxArch = nx / 0.24;
  float peakY = 0.44 - (1.14 * arch + breath * arch) * exp(-nxArch * nxArch);
  float jit = jitter * (0.09 * sin(nx * 11.0 + time * 5.2) * cos(time * 2.7));
  float sineY = 0.06 + 0.34 * sin(nx * 5.2 - time * 2.2);
  float flatY = 0.56;
  float y = mix(peakY, sineY, sine) + jit;
  y = mix(y, flatY, drop);
  return clamp(y, -0.88, 0.88);
}

// Squared distance from grid cell (cx, cy) to the curve in isotropic cell units.
float curveDistance2Cells(float cx, float cy, float cols, float rows, float time, float arch, float sine, float drop, float jitter) {
  float minD2 = 1e6;
  const int SAMPLES = 32;
  float halfC = max((cols - 1.0) * 0.5, 1.0);
  float halfR = max((rows - 1.0) * 0.5, 1.0);
  float maxC = max(cols - 1.0, 1.0);
  float prevX = 0.0;
  float prevY = halfR + evalCurveY(-1.0, time, arch, sine, drop, jitter) * (halfR * 0.86);
  for (int i = 1; i <= SAMPLES; i++) {
    float frac = float(i) / float(SAMPLES);
    float curX = maxC * frac;
    float nx = (curX - halfC) / halfC;
    float curY = halfR + evalCurveY(nx, time, arch, sine, drop, jitter) * (halfR * 0.86);
    float2 ba = float2(curX - prevX, curY - prevY);
    float2 pa = float2(cx - prevX, cy - prevY);
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1e-5), 0.0, 1.0);
    float2 diff = pa - ba * h;
    minD2 = min(minD2, dot(diff, diff));
    prevX = curX;
    prevY = curY;
  }
  return minD2;
}

half4 main(float2 position) {
  float pitch = grid.x;
  float cols = grid.y;
  float rows = grid.z;
  float2 o = origin.xy;

  float time = motion.x;
  float arch = motion.y;
  float sine = motion.z;
  float drop = motion.w;

  float wPrism = weights.x;
  float wAmber = weights.y;
  float wWhite = weights.z;
  float wRed = weights.w;

  bool dark = flags.x > 0.5;
  bool hc = flags.y > 0.5;
  float jitter = flags.z;
  bool still = flags.w > 0.5;

  float2 g = (position - o) / pitch;
  float2 baseCell = floor(g);
  if (baseCell.x < -1.0 || baseCell.y < -1.0 || baseCell.x > cols || baseCell.y > rows) {
    return half4(0.0);
  }

  float halfPx = 0.55;
  float uPulse = fract(time * 0.22);
  float uRecon = fract(time * 0.48);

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

      float nx = (cx - (cols - 1.0) * 0.5) / max((cols - 1.0) * 0.5, 1.0);
      float ny = (cy - (rows - 1.0) * 0.5) / max((rows - 1.0) * 0.5, 1.0);

      // Seamless borderless dissolve into Settings background
      float edgeMask = smooth01(1.03, 0.72, abs(nx)) * smooth01(1.06, 0.82, abs(ny));
      if (edgeMask <= 0.005) continue;

      float d2Cells = curveDistance2Cells(cx, cy, cols, rows, time, arch, sine, drop, jitter);
      float onBeam = exp(-d2Cells / 0.28);
      float softGlow = 0.34 * exp(-sqrt(d2Cells) / 0.72);

      // Brightness pulse along the curve
      float nearB = 0.72;
      if (!still) {
        if (wWhite > 0.35) {
          float sx = -1.2 + 2.4 * uRecon;
          float dx = nx - sx;
          float wScan = dx <= 0.0 ? 0.26 : 0.12;
          float scan = exp(-(dx * dx) / (wScan * wScan));
          nearB = 0.24 + 0.76 * scan;
        } else if (wRed > 0.5) {
          nearB = 0.44 + 0.06 * sin(time * 1.6);
        } else {
          float pulse = 0.0;
          if (uPulse <= 0.80) {
            float px = -1.25 + 2.50 * (uPulse / 0.80);
            float dx = nx - px;
            float wp = dx >= 0.0 ? 0.18 : 0.34;
            pulse = exp(-(dx * dx) / (wp * wp));
          }
          nearB = (0.64 - 0.14 * wAmber) + 0.38 * pulse;
        }
      } else if (wRed > 0.5) {
        nearB = 0.48;
      }

      float P = clamp(max(onBeam, softGlow) * nearB, 0.0, 1.0);
      float fresh = clamp((onBeam * nearB + 0.015) / (P + 0.03), 0.0, 1.0);

      float a0Base = dark ? (hc ? 0.075 : 0.052) : (hc ? 0.095 : 0.072);
      float a0 = a0Base * (1.0 - 0.72 * smooth01(0.35, 0.95, abs(ny)));
      float topA = dark ? 0.96 : 0.98;
      float pSafe = max(P, 1e-4);
      float dotAlpha = (a0 + (topA - a0) * pow(pSafe, (dark ? 0.88 : 0.78) * mix(1.4, 1.0, fresh))) * edgeMask;
      if (dotAlpha <= 0.005) continue;

      float shrink = 1.0 + ((0.82 + 0.18 * fresh) - 1.0) * smooth01(0.03, 0.20, P);
      float dotR = (0.24 + 0.18 * pow(pSafe, 0.6)) * shrink * pitch;

      float tH = clamp((0.52 - ny) / 1.10, 0.0, 1.0);
      float3 cPrism = prismColor(tH, dark);
      float3 cAmber = dark ? float3(0.96, 0.66, 0.20) : float3(0.80, 0.44, 0.02);
      float3 cWhite = dark ? float3(0.82, 0.88, 0.96) : float3(0.24, 0.30, 0.42);
      float3 cRed   = dark ? float3(0.92, 0.30, 0.27) : float3(0.82, 0.16, 0.12);

      float3 baseCol = cPrism * wPrism + cAmber * wAmber + cWhite * wWhite + cRed * wRed;
      float3 coreCol = dark ? float3(0.97, 0.99, 1.00) : float3(0.06, 0.10, 0.20);
      float coreT = clamp(P * P * 1.1, 0.0, dark ? 0.88 : 0.40) * (0.30 + 0.70 * fresh) * (1.0 - 0.65 * wRed);
      float3 rgb = mix(baseCol, coreCol, coreT);

      if (dark && P > 0.12 && wRed < 0.7) {
        float haloPeak = 0.22 * P * P * edgeMask;
        float haloR = dotR * 2.4;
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
