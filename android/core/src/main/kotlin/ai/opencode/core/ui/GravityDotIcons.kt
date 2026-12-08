package ai.opencode.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp

/**
 * 7x7 Nothing-style dot-matrix UI icons for Gravity (Settings rows, project picker, composer + menu).
 */
internal object GravityDotIcons {
    fun bitmapFor(sfName: String): IntArray? = glyphs[sfName]

    private val palette = intArrayOf(
        0b0111100,
        0b1000010,
        0b1010101,
        0b1000001,
        0b1010011,
        0b1000100,
        0b0111000,
    )

    private val globe = intArrayOf(
        0b0111110,
        0b1001001,
        0b1111111,
        0b1001001,
        0b1111111,
        0b1001001,
        0b0111110,
    )

    private val bubble = intArrayOf(
        0b0111110,
        0b1000001,
        0b1010101,
        0b1000001,
        0b0111110,
        0b0110000,
        0b0100000,
    )

    private val waveform = intArrayOf(
        0b0001000,
        0b0001000,
        0b0101010,
        0b1101011,
        0b0101010,
        0b0001000,
        0b0001000,
    )

    private val flask = intArrayOf(
        0b0111110,
        0b0010100,
        0b0010100,
        0b0100010,
        0b1010101,
        0b1001001,
        0b0111110,
    )

    private val hammer = intArrayOf(
        0b0011100,
        0b0111110,
        0b0001000,
        0b0001000,
        0b0001000,
        0b0001000,
        0b0001000,
    )

    private val folder = intArrayOf(
        0b1110000,
        0b1001110,
        0b1000001,
        0b1000001,
        0b1000001,
        0b1000001,
        0b0111110,
    )

    private val search = intArrayOf(
        0b0111000,
        0b1000100,
        0b1000100,
        0b0111000,
        0b0000100,
        0b0000010,
        0b0000001,
    )

    private val camera = intArrayOf(
        0b0011100,
        0b1100011,
        0b1001001,
        0b1011101,
        0b1001001,
        0b1000001,
        0b1111111,
    )

    private val photo = intArrayOf(
        0b1111111,
        0b1000011,
        0b1000001,
        0b1001001,
        0b1010101,
        0b1100011,
        0b1111111,
    )

    private val location = intArrayOf(
        0b0000001,
        0b0000111,
        0b0011001,
        0b1100010,
        0b0011010,
        0b0001100,
        0b0000100,
    )

    private val glyphs: Map<String, IntArray> = mapOf(
        "paintpalette" to palette,
        "paintpalette.fill" to palette,
        "globe" to globe,
        "bubble.left" to bubble,
        "bubble.left.fill" to bubble,
        "waveform" to waveform,
        "flask" to flask,
        "flask.fill" to flask,
        "hammer.fill" to hammer,
        "folder" to folder,
        "folder.fill" to folder,
        "magnifyingglass" to search,
        "camera" to camera,
        "camera.fill" to camera,
        "photo" to photo,
        "photo.on.rectangle" to photo,
        "photo.on.rectangle.angled" to photo,
        "location" to location,
        "location.fill" to location,
    )
}

@Composable
internal fun GravityDotIconCanvas(
    bitmap: IntArray,
    contentDescription: String?,
    size: Dp,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val semanticsModifier = if (contentDescription != null) {
        modifier.size(size).semantics { this.contentDescription = contentDescription }
    } else {
        modifier.size(size)
    }
    Canvas(semanticsModifier) {
        val cols = 7
        val step = this.size.minDimension / (cols + 1.2f)
        val ox = (this.size.width - (cols - 1) * step) / 2f
        val oy = (this.size.height - (cols - 1) * step) / 2f
        val dotR = step * 0.34f
        val resolvedTint = if (tint == Color.Unspecified) Color.White else tint
        val dimColor = resolvedTint.copy(alpha = resolvedTint.alpha * 0.10f)
        for (r in 0 until cols) {
            val mask = bitmap[r]
            for (c in 0 until cols) {
                val on = ((mask shr (cols - 1 - c)) and 1) == 1
                val pos = Offset(ox + c * step, oy + r * step)
                drawCircle(
                    color = if (on) resolvedTint else dimColor,
                    radius = if (on) dotR else dotR * 0.68f,
                    center = pos,
                )
            }
        }
    }
}
