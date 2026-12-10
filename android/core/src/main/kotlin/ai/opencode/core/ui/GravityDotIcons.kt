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
 * 9x9 Nothing-style dot-matrix UI icons for Gravity (Drawer, Settings, Composer, and Menus).
 */
internal object GravityDotIcons {
    fun bitmapFor(sfName: String): IntArray? = glyphs[sfName]

    // Fixed symmetrical 9x9 magnifying glass (round lens top-left + clean 45° handle)
    private val search = intArrayOf(
        0b001110000,
        0b010001000,
        0b100000100,
        0b100000100,
        0b100000100,
        0b010001000,
        0b001110100,
        0b000000010,
        0b000000001,
    )

    // Settings / Manage Servers gear (9x9)
    private val gear = intArrayOf(
        0b000101000,
        0b010111010,
        0b001101100,
        0b111000111,
        0b010010010,
        0b111000111,
        0b001101100,
        0b010111010,
        0b000101000,
    )

    // New Session (square with diagonal edit pen)
    private val newSession = intArrayOf(
        0b111110001,
        0b100000011,
        0b100000110,
        0b100001100,
        0b100011001,
        0b100110001,
        0b100000001,
        0b100000001,
        0b111111111,
    )

    private val palette = intArrayOf(
        0b001111000,
        0b010000100,
        0b100101010,
        0b100000001,
        0b101000011,
        0b100001110,
        0b010010000,
        0b001100000,
        0b000000000,
    )

    private val globe = intArrayOf(
        0b001111100,
        0b010010010,
        0b101010101,
        0b111111111,
        0b101010101,
        0b111111111,
        0b101010101,
        0b010010010,
        0b001111100,
    )

    private val bubble = intArrayOf(
        0b011111110,
        0b100000001,
        0b101010101,
        0b100000001,
        0b100000001,
        0b011111110,
        0b011000000,
        0b010100000,
        0b010000000,
    )

    private val waveform = intArrayOf(
        0b000010000,
        0b000010000,
        0b001010100,
        0b101010101,
        0b101010101,
        0b001010100,
        0b001010100,
        0b000010000,
        0b000010000,
    )

    private val flask = intArrayOf(
        0b001111100,
        0b000101000,
        0b000101000,
        0b001000100,
        0b010000010,
        0b100101001,
        0b101111101,
        0b100000001,
        0b011111110,
    )

    private val hammer = intArrayOf(
        0b001111000,
        0b011111100,
        0b000110000,
        0b000110000,
        0b000110000,
        0b000110000,
        0b000110000,
        0b000110000,
        0b000110000,
    )

    private val folder = intArrayOf(
        0b111100000,
        0b100011110,
        0b100000001,
        0b100000001,
        0b100000001,
        0b100000001,
        0b100000001,
        0b100000001,
        0b011111110,
    )

    private val camera = intArrayOf(
        0b000111000,
        0b011000110,
        0b100000001,
        0b100111001,
        0b101000101,
        0b101010101,
        0b100111001,
        0b100000001,
        0b111111111,
    )

    private val photo = intArrayOf(
        0b111111111,
        0b100000001,
        0b100100001,
        0b100000101,
        0b100001011,
        0b100110101,
        0b101011001,
        0b110000001,
        0b111111111,
    )

    private val location = intArrayOf(
        0b000000001,
        0b000000111,
        0b000111001,
        0b011000010,
        0b100010010,
        0b000110100,
        0b000010100,
        0b000011000,
        0b000010000,
    )

    private val pin = intArrayOf(
        0b001111100,
        0b000101000,
        0b000101000,
        0b001111100,
        0b011111110,
        0b000010000,
        0b000010000,
        0b000010000,
        0b000010000,
    )

    private val pinSlash = intArrayOf(
        0b101111100,
        0b010101000,
        0b001101000,
        0b001111100,
        0b011111110,
        0b000011000,
        0b000010100,
        0b000010010,
        0b000010001,
    )

    private val pencil = intArrayOf(
        0b000000110,
        0b000001101,
        0b000011010,
        0b000110100,
        0b001101000,
        0b011010000,
        0b110100000,
        0b101000000,
        0b111000000,
    )

    private val copy = intArrayOf(
        0b000111111,
        0b000100001,
        0b000100001,
        0b111110001,
        0b100010001,
        0b100010001,
        0b100011111,
        0b100001000,
        0b111111000,
    )

    private val unread = intArrayOf(
        0b000000011,
        0b111111011,
        0b110001100,
        0b101010001,
        0b100100001,
        0b100000001,
        0b100000001,
        0b100000001,
        0b111111111,
    )

    private val envelopeOpen = intArrayOf(
        0b000010000,
        0b001101100,
        0b010000010,
        0b101000101,
        0b100101001,
        0b100010001,
        0b100000001,
        0b100000001,
        0b111111111,
    )

    private val bell = intArrayOf(
        0b000010000,
        0b001111100,
        0b010000010,
        0b010000010,
        0b010000010,
        0b100000001,
        0b111111111,
        0b000000000,
        0b000111000,
    )

    private val bellSlash = intArrayOf(
        0b100010000,
        0b011111100,
        0b011000010,
        0b010100010,
        0b010010010,
        0b100001001,
        0b111111111,
        0b000000010,
        0b000111001,
    )

    private val compact = intArrayOf(
        0b000010000,
        0b001010100,
        0b000111000,
        0b111111111,
        0b000000000,
        0b111111111,
        0b000111000,
        0b001010100,
        0b000010000,
    )

    private val branch = intArrayOf(
        0b011000110,
        0b011000110,
        0b010000010,
        0b010001100,
        0b011110000,
        0b010000000,
        0b010000000,
        0b011000000,
        0b011000000,
    )

    private val share = intArrayOf(
        0b000010000,
        0b000111000,
        0b001010100,
        0b000010000,
        0b110010011,
        0b100010001,
        0b100000001,
        0b100000001,
        0b111111111,
    )

    private val terminal = intArrayOf(
        0b111111111,
        0b100000001,
        0b101000001,
        0b100100001,
        0b101000001,
        0b100011101,
        0b100000001,
        0b100000001,
        0b111111111,
    )

    private val info = intArrayOf(
        0b001111100,
        0b010000010,
        0b100010001,
        0b100000001,
        0b100010001,
        0b100010001,
        0b100010001,
        0b010000010,
        0b001111100,
    )

    private val feedback = intArrayOf(
        0b011111110,
        0b100010001,
        0b100010001,
        0b100010001,
        0b100000001,
        0b100010001,
        0b011111110,
        0b011000000,
        0b010000000,
    )

    private val trash = intArrayOf(
        0b000111000,
        0b111111111,
        0b010000010,
        0b010101010,
        0b010101010,
        0b010101010,
        0b010101010,
        0b010000010,
        0b011111110,
    )

    private val doc = intArrayOf(
        0b011111000,
        0b010001100,
        0b010001010,
        0b010001110,
        0b010111010,
        0b010000010,
        0b010111010,
        0b010000010,
        0b011111110,
    )

    private val plus = intArrayOf(
        0b000000000,
        0b000010000,
        0b000010000,
        0b000010000,
        0b011111110,
        0b000010000,
        0b000010000,
        0b000010000,
        0b000000000,
    )

    private val mic = intArrayOf(
        0b000111000,
        0b000111000,
        0b000111000,
        0b000111000,
        0b010111010,
        0b010000010,
        0b001111100,
        0b000010000,
        0b000111000,
    )

    private val arrowUp = intArrayOf(
        0b000010000,
        0b000111000,
        0b001010100,
        0b010010010,
        0b000010000,
        0b000010000,
        0b000010000,
        0b000010000,
        0b000000000,
    )

    private val stop = intArrayOf(
        0b000000000,
        0b011111110,
        0b011111110,
        0b011111110,
        0b011111110,
        0b011111110,
        0b011111110,
        0b011111110,
        0b000000000,
    )

    private val serverRack = intArrayOf(
        0b011111110,
        0b100000101,
        0b101100001,
        0b011111110,
        0b000000000,
        0b011111110,
        0b100000101,
        0b101100001,
        0b011111110,
    )

    private val cpu = intArrayOf(
        0b001010100,
        0b011111110,
        0b110000011,
        0b010111010,
        0b110111011,
        0b010111010,
        0b110000011,
        0b011111110,
        0b001010100,
    )

    private val returnKey = intArrayOf(
        0b000000000,
        0b000000010,
        0b000000010,
        0b001000010,
        0b011000010,
        0b111111110,
        0b011000000,
        0b001000000,
        0b000000000,
    )

    private val speakerWave = intArrayOf(
        0b000100010,
        0b001100001,
        0b111101001,
        0b111100101,
        0b111100101,
        0b111100101,
        0b111101001,
        0b001100001,
        0b000100010,
    )

    private val speakerMute = intArrayOf(
        0b000010000,
        0b000110000,
        0b011110000,
        0b011110101,
        0b011110010,
        0b011110101,
        0b011110000,
        0b000110000,
        0b000010000,
    )

    // Steer / turn-up-right arrow (9x9)
    private val turnUpRight = intArrayOf(
        0b000001000,
        0b000001100,
        0b001111110,
        0b010001100,
        0b100001000,
        0b100000000,
        0b100000000,
        0b100000000,
        0b000000000,
    )

    // Queue / text-badge-plus (9x9)
    private val queueAdd = intArrayOf(
        0b000000100,
        0b111101110,
        0b000000100,
        0b000000000,
        0b111111000,
        0b000000000,
        0b111111110,
        0b000000000,
        0b111110000,
    )

    // Revert / U-turn backward arrow (9x9)
    private val revertBack = intArrayOf(
        0b001000000,
        0b011000000,
        0b111111100,
        0b011000010,
        0b001000001,
        0b000000001,
        0b000000010,
        0b000111100,
        0b000000000,
    )

    private val glyphs: Map<String, IntArray> = mapOf(
        "magnifyingglass" to search,
        "gearshape" to gear,
        "gearshape.fill" to gear,
        "square.and.pencil" to newSession,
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
        "camera" to camera,
        "camera.fill" to camera,
        "photo" to photo,
        "photo.on.rectangle" to photo,
        "photo.on.rectangle.angled" to photo,
        "doc" to doc,
        "doc.fill" to doc,
        "doc.text" to doc,
        "location" to location,
        "location.fill" to location,
        "pin" to pin,
        "pin.fill" to pin,
        "pin.slash" to pinSlash,
        "pencil" to pencil,
        "square.on.square" to copy,
        "envelope.badge" to unread,
        "envelope.open" to envelopeOpen,
        "bell" to bell,
        "bell.slash" to bellSlash,
        "bell.badge.fill" to bell,
        "rectangle.compress.vertical" to compact,
        "arrow.triangle.branch" to branch,
        "square.and.arrow.up" to share,
        "terminal" to terminal,
        "safari" to globe,
        "info.circle" to info,
        "exclamationmark.bubble" to feedback,
        "trash" to trash,
        "plus" to plus,
        "mic" to mic,
        "mic.fill" to mic,
        "arrow.up" to arrowUp,
        "stop.fill" to stop,
        "server.rack" to serverRack,
        "cpu" to cpu,
        "return" to returnKey,
        "speaker.wave.2" to speakerWave,
        "speaker.wave.2.fill" to speakerWave,
        "speaker.wave.3.fill" to speakerWave,
        "speaker.fill" to speakerMute,
        "arrow.turn.up.right" to turnUpRight,
        "text.badge.plus" to queueAdd,
        "arrow.uturn.backward" to revertBack,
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
        val cols = 9
        val step = this.size.minDimension / (cols + 0.8f)
        val ox = (this.size.width - (cols - 1) * step) / 2f
        val oy = (this.size.height - (cols - 1) * step) / 2f
        val dotR = step * 0.36f
        val resolvedTint = if (tint == Color.Unspecified) Color.White else tint
        val dimColor = resolvedTint.copy(alpha = resolvedTint.alpha * 0.08f)
        for (r in 0 until cols) {
            val mask = bitmap[r]
            for (c in 0 until cols) {
                val on = ((mask shr (cols - 1 - c)) and 1) == 1
                val pos = Offset(ox + c * step, oy + r * step)
                drawCircle(
                    color = if (on) resolvedTint else dimColor,
                    radius = if (on) dotR else dotR * 0.62f,
                    center = pos,
                )
            }
        }
    }
}
