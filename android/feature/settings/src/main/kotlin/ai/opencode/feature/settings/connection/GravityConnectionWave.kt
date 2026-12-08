package ai.opencode.feature.settings.connection

import ai.opencode.core.motion.rememberReduceMotion
import ai.opencode.core.sharing.SharedKeys
import ai.opencode.core.sharing.shared
import ai.opencode.core.ui.GravityLedPalette
import ai.opencode.core.ui.OpenCodeTheme
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Gravity's borderless Hero connection wave for Settings (`ConnectionCard`).
 *
 * Uses the exact same high-performance architecture as [ConnectionScopeView]:
 * - CPU evaluates the 1D curve and phosphor afterglow on a tiny `cols × rows` grid (~55 × 21)
 *   and uploads it to a double-buffered `ARGB_8888` [Bitmap] (`FILTER_MODE_NEAREST`).
 * - GPU runs a zero-loop AGSL [RuntimeShader] (1 texture lookup per pixel) for crisp anti-aliased
 *   LED discs, analytical bloom, inverted Gravity spectrum, and borderless edge falloff.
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
    val ledPaletteId by remember { shared(SharedKeys.ledPalette).flow }.collectAsState()
    val ledPalette = remember(ledPaletteId) { GravityLedPalette.fromId(ledPaletteId) }
    val renderer = remember { GravityConnectionWaveRenderer() }
    var frameNanos by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isPaused, reduceMotion) {
        if (isPaused || reduceMotion) return@LaunchedEffect
        renderer.resetClock()
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                // 60 fps cap without starving other UI work
                if (now - last >= 14_000_000L) {
                    last = now
                    frameNanos = now
                }
            }
        }
    }

    Canvas(modifier) {
        val status = monitor.display.status
        if (!reduceMotion) {
            frameNanos
        }
        renderer.isDark = isDark
        renderer.isStill = reduceMotion
        renderer.highContrast = highContrast
        renderer.ledPalette = ledPalette
        renderer.draw(this, status)
    }
}

private class GravityConnectionWaveRenderer {
    companion object {
        const val FIELD_SCALE = 1.25f
        private const val AFTERGLOW = 0.16f
    }

    var isDark = true
    var isStill = false
    var highContrast = false
    var ledPalette = GravityLedPalette.Gravity

    private val shader = RuntimeShader(GRAVITY_CONNECTION_HERO_SHADER)
    private val brush = ShaderBrush(shader)
    private var grid: DotScopeGrid? = null
    private var fields: List<Pair<Bitmap, BitmapShader>> = emptyList()
    private var frameIndex = 0
    private var pixels = IntArray(0)
    private var light = FloatArray(0)
    private var inst = FloatArray(0)
    private var ys = FloatArray(0)
    private var colBright = FloatArray(0)

    private var simTime = 1.6f
    private var lastNanos = -1L
    private var freshSeed = true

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
        freshSeed = true
    }

    private fun prepareGrid(scope: DrawScope): DotScopeGrid? {
        val width = scope.size.width.toInt()
        val height = scope.size.height.toInt()
        if (width < 1 || height < 1 || scope.density <= 0f) return null
        val next = DotScopeGrid(width, height, scope.density, requestedPitch = 6.8f)
        if (next != grid) {
            grid = next
            pixels = IntArray(next.count)
            light = FloatArray(next.count)
            inst = FloatArray(next.count)
            ys = FloatArray(next.columns)
            colBright = FloatArray(next.columns)
            fields = List(2) {
                val bitmap = Bitmap.createBitmap(next.columns, next.rows, Bitmap.Config.ARGB_8888)
                bitmap to BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                    filterMode = BitmapShader.FILTER_MODE_NEAREST
                }
            }
            frameIndex = 0
            freshSeed = true
        }
        return grid
    }

    fun draw(scope: DrawScope, status: ConnectionHealth.Status) {
        val grid = prepareGrid(scope) ?: return
        if (fields.isEmpty()) return
        val (bitmap, fieldShader) = fields[frameIndex]
        frameIndex = (frameIndex + 1) % fields.size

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

        rasterizeField(grid, dt)
        bitmap.setPixels(pixels, 0, grid.columns, 0, 0, grid.columns, grid.rows)
        shader.setInputShader("field", fieldShader)

        val stops = ledPalette.waveStops(isDark)
        shader.setFloatUniform("pal0", stops[0].red, stops[0].green, stops[0].blue)
        shader.setFloatUniform("pal1", stops[1].red, stops[1].green, stops[1].blue)
        shader.setFloatUniform("pal2", stops[2].red, stops[2].green, stops[2].blue)
        shader.setFloatUniform("pal3", stops[3].red, stops[3].green, stops[3].blue)
        shader.setFloatUniform("grid", grid.pitch, grid.columns.toFloat(), grid.rows.toFloat(), grid.scale)
        shader.setFloatUniform("origin", grid.originX, grid.originY, grid.width, grid.height)
        shader.setFloatUniform("weights", wPrism, wAmber, wWhite, wRed)
        shader.setFloatUniform(
            "flags",
            if (isDark) 1f else 0f,
            if (highContrast) 1f else 0f,
            FIELD_SCALE,
            if (isStill) 1f else 0f,
        )
        scope.drawRect(brush)
    }

    private fun evalCurveY(nx: Float): Float {
        val breath = 0.035f * sin(simTime * 1.4f)
        val nxArch = nx / 0.25f
        val peakY = 0.34f - (0.94f * arch + breath * arch) * exp(-nxArch * nxArch)
        val jit = jitter * (0.08f * sin(nx * 11.0f + simTime * 5.2f) * cos(simTime * 2.7f))
        val sineY = 0.02f + 0.30f * sin(nx * 5.2f - simTime * 2.2f)
        val flatY = 0.42f
        val y = (peakY * (1f - sine) + sineY * sine) + jit
        val out = y * (1f - drop) + flatY * drop
        return out.coerceIn(-0.82f, 0.82f)
    }

    private fun rasterizeField(grid: DotScopeGrid, dt: Float) {
        val cols = grid.columns
        val rows = grid.rows
        val halfC = max((cols - 1) * 0.5f, 1f)
        val halfR = max((rows - 1) * 0.5f, 1f)

        val uPulse = (simTime * 0.22f) % 1.0f
        val uRecon = (simTime * 0.48f) % 1.0f

        for (i in 0 until cols) {
            val nx = (i - halfC) / halfC
            ys[i] = halfR + evalCurveY(nx) * (halfR * 0.86f)
            colBright[i] = when {
                isStill -> if (wRed > 0.5f) 0.48f else 0.82f
                wWhite > 0.35f -> {
                    val sx = -1.2f + 2.4f * uRecon
                    val dx = nx - sx
                    val wScan = if (dx <= 0f) 0.26f else 0.12f
                    val scan = exp(-(dx * dx) / (wScan * wScan))
                    0.24f + 0.76f * scan
                }
                wRed > 0.5f -> 0.44f + 0.06f * sin(simTime * 1.6f)
                else -> {
                    val pulse = if (uPulse <= 0.80f) {
                        val px = -1.25f + 2.50f * (uPulse / 0.80f)
                        val dx = nx - px
                        val wp = if (dx >= 0f) 0.18f else 0.34f
                        exp(-(dx * dx) / (wp * wp))
                    } else 0f
                    (0.64f - 0.14f * wAmber) + 0.38f * pulse
                }
            }
        }

        inst.fill(0f)
        // Rasterize segment distances in isotropic cell units (only within +-4 rows of the curve)
        for (i in 0 until cols) {
            val b = colBright[i]
            val segStart = max(0, i - 1)
            val segEnd = min(cols - 2, i)
            val yCenter = ys[i]
            val jLo = max(0, (yCenter - 4f).toInt())
            val jHi = min(rows - 1, (yCenter + 4f).toInt())
            for (j in jLo..jHi) {
                var minD2 = 1e6f
                for (s in segStart..segEnd) {
                    val ax = s.toFloat()
                    val ay = ys[s]
                    val bx = (s + 1).toFloat()
                    val by = ys[s + 1]
                    val dx = bx - ax
                    val dy = by - ay
                    val l2 = dx * dx + dy * dy
                    val t = (((i - ax) * dx + (j - ay) * dy) / max(l2, 1e-5f)).coerceIn(0f, 1f)
                    val ex = i - (ax + t * dx)
                    val ey = j - (ay + t * dy)
                    val d2 = ex * ex + ey * ey
                    if (d2 < minD2) minD2 = d2
                }
                val onBeam = exp(-minD2 / 0.28f)
                val softGlow = 0.32f * exp(-sqrt(minD2) / 0.72f)
                val v = min(FIELD_SCALE, (onBeam + softGlow) * b)
                val idx = j * cols + i
                if (v > inst[idx]) inst[idx] = v
            }
        }

        val keep = if (isStill || freshSeed) 0f else exp(-dt / AFTERGLOW)
        freshSeed = false
        for (idx in 0 until grid.count) {
            val nowV = inst[idx]
            val prevV = light[idx] * keep
            val curV = max(nowV, prevV)
            light[idx] = curV
            val freshness = if (curV > 1e-4f) min(1f, nowV / curV) else 0f
            val rByte = (curV / FIELD_SCALE * 255f).roundToInt().coerceIn(0, 255)
            val gByte = (freshness * 255f).roundToInt().coerceIn(0, 255)
            pixels[idx] = (0xFF shl 24) or (rByte shl 16) or (gByte shl 8)
        }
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
uniform shader field;
uniform float4 grid;    // pitch (px), cols, rows, scale (px/dp)
uniform float4 origin;  // originX (px), originY (px), width (dp), height (dp)
uniform float4 weights; // wPrism, wAmber, wWhite, wRed
uniform float4 flags;   // isDark, highContrast, fieldScale, isStill
uniform float3 pal0;
uniform float3 pal1;
uniform float3 pal2;
uniform float3 pal3;

float smooth01(float e0, float e1, float x) {
  float t = clamp((x - e0) / (e1 - e0), 0.0, 1.0);
  return t * t * (3.0 - 2.0 * t);
}

float3 prismColor(float t) {
  float u = clamp(t, 0.0, 1.0);
  if (u < 0.34) return mix(pal0, pal1, smooth01(0.0, 0.34, u));
  if (u < 0.68) return mix(pal1, pal2, smooth01(0.34, 0.68, u));
  return mix(pal2, pal3, smooth01(0.68, 1.0, u));
}

half4 main(float2 position) {
  float pitch = grid.x;
  float cols = grid.y;
  float rows = grid.z;
  float2 o = origin.xy;

  float2 g = (position - o) / pitch;
  float2 cell = floor(g);
  if (cell.x < 0.0 || cell.y < 0.0 || cell.x >= cols || cell.y >= rows) return half4(0.0);

  float2 ctr = o + (cell + 0.5) * pitch;
  float d = length(position - ctr);
  float4 f = float4(field.eval(cell + 0.5));

  float nx = (cell.x - (cols - 1.0) * 0.5) / max((cols - 1.0) * 0.5, 1.0);
  float ny = (cell.y - (rows - 1.0) * 0.5) / max((rows - 1.0) * 0.5, 1.0);
  float edgeMask = smooth01(1.03, 0.72, abs(nx)) * smooth01(1.05, 0.76, abs(ny));
  if (edgeMask <= 0.005) return half4(0.0);

  bool dark = flags.x > 0.5;
  bool hc = flags.y > 0.5;
  float fieldScale = flags.z;

  float P = clamp(f.r * fieldScale, 0.0, 1.0);
  float fresh = f.g;

  float a0Base = dark ? (hc ? 0.075 : 0.052) : (hc ? 0.095 : 0.072);
  float a0 = a0Base * (1.0 - 0.72 * smooth01(0.35, 0.95, abs(ny)));
  float topA = dark ? 0.96 : 0.98;
  float pSafe = max(P, 1e-4);
  float dotAlpha = a0 + (topA - a0) * pow(pSafe, (dark ? 0.88 : 0.78) * mix(1.4, 1.0, fresh));

  float shrink = 1.0 + ((0.82 + 0.18 * fresh) - 1.0) * smooth01(0.03, 0.20, P);
  float dotR = (0.24 + 0.18 * pow(pSafe, 0.6)) * shrink * pitch;
  float cov = clamp(dotR - d + 0.5, 0.0, 1.0);
  float halo = (dark ? 0.22 : 0.0) * P * P * exp(-max(d - dotR, 0.0) / (0.14 * pitch)) * (1.0 - cov);
  float alpha = (dotAlpha * cov + halo) * edgeMask;
  if (alpha <= 0.004) return half4(0.0);

  float tH = clamp((0.46 - ny) / 1.06, 0.0, 1.0);
  float3 cPrism = prismColor(tH);
  float3 cAmber = dark ? float3(0.96, 0.66, 0.20) : float3(0.80, 0.44, 0.02);
  float3 cWhite = dark ? float3(0.82, 0.88, 0.96) : float3(0.24, 0.30, 0.42);
  float3 cRed   = dark ? float3(0.92, 0.30, 0.27) : float3(0.82, 0.16, 0.12);

  float3 baseCol = cPrism * weights.x + cAmber * weights.y + cWhite * weights.z + cRed * weights.w;
  float3 coreCol = dark ? float3(0.97, 0.99, 1.00) : float3(0.06, 0.10, 0.20);
  float coreT = clamp(P * P * 1.1, 0.0, dark ? 0.88 : 0.40) * (0.30 + 0.70 * fresh) * (1.0 - 0.65 * weights.w);
  float3 rgb = mix(baseCol, coreCol, coreT);

  return half4(half3(rgb * alpha), half(alpha));
}
"""
