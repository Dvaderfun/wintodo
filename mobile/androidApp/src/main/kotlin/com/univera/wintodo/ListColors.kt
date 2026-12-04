package com.univera.wintodo

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.univera.wintodo.shared.*
import kotlin.math.hypot

internal data class ListAccent(val ink: Color, val onInk: Color, val container: Color, val onContainer: Color)

// Express list identity through a strong accent, softer tonal buttons, and lightly tinted paper.
// CIELAB L* is perceptual lightness (0–100), so the same role pairs work across the seed hues.
private class Palette(seed: Int) {
    private val lab = Color(seed or 0xFF000000.toInt()).convert(ColorSpaces.CieLab)
    private val chroma = hypot(lab.green, lab.blue).coerceAtLeast(1f)
    private fun tone(level: Int, strength: Float): Color {
        if (level == 100) return Color.White
        // Reduce chroma near black/white to keep pastels and dark surfaces within sRGB.
        val scale = minOf(strength, level * 1.3f / chroma, (100 - level) * 1.8f / chroma)
        return Color(level.toFloat(), lab.green * scale, lab.blue * scale, colorSpace = ColorSpaces.CieLab).convert(ColorSpaces.Srgb)
    }
    private fun primary(t: Int) = tone(t, 1f)
    private fun secondary(t: Int) = tone(t, .47f)
    private fun tertiary(t: Int) = tone(t, .72f)
    private fun neutral(t: Int) = tone(t, .18f)
    private fun variant(t: Int) = tone(t, .32f)

    val lightMark by lazy { ListAccent(primary(40), Color.White, primary(90), primary(20)) }
    val darkMark by lazy { ListAccent(primary(80), primary(20), primary(30), primary(90)) }
    val light by lazy { scheme(false) }
    val dark by lazy { scheme(true) }

    private fun scheme(dark: Boolean): ColorScheme {
        fun t(light: Int, night: Int) = if (dark) night else light
        val mark = if (dark) darkMark else lightMark
        val surface = neutral(t(98, 6))
        val ink = neutral(t(10, 90))
        // Start with Material's semantic error and scrim roles; no wallpaper color can leak in.
        return (if (dark) darkColorScheme() else lightColorScheme()).copy(
            primary = mark.ink, onPrimary = mark.onInk, primaryContainer = mark.container, onPrimaryContainer = mark.onContainer,
            secondary = secondary(t(40, 80)), onSecondary = secondary(t(100, 20)),
            secondaryContainer = secondary(t(90, 30)), onSecondaryContainer = secondary(t(20, 90)),
            tertiary = tertiary(t(40, 80)), onTertiary = tertiary(t(100, 20)),
            tertiaryContainer = tertiary(t(90, 30)), onTertiaryContainer = tertiary(t(20, 90)),
            background = surface, onBackground = ink, surface = surface, onSurface = ink, surfaceTint = mark.ink,
            surfaceVariant = variant(t(90, 30)), onSurfaceVariant = variant(t(30, 80)),
            surfaceDim = neutral(t(87, 6)), surfaceBright = neutral(t(98, 24)),
            surfaceContainerLowest = neutral(t(100, 4)), surfaceContainerLow = neutral(t(96, 10)),
            surfaceContainer = neutral(t(94, 12)), surfaceContainerHigh = neutral(t(92, 17)),
            surfaceContainerHighest = neutral(t(90, 22)), outline = variant(t(50, 60)), outlineVariant = variant(t(80, 30)),
            inverseSurface = neutral(t(20, 90)), inverseOnSurface = neutral(t(95, 20)), inversePrimary = primary(t(80, 40)),
            primaryFixed = primary(90), primaryFixedDim = primary(80), onPrimaryFixed = primary(10), onPrimaryFixedVariant = primary(30),
            secondaryFixed = secondary(90), secondaryFixedDim = secondary(80), onSecondaryFixed = secondary(10), onSecondaryFixedVariant = secondary(30),
            tertiaryFixed = tertiary(90), tertiaryFixedDim = tertiary(80), onTertiaryFixed = tertiary(10), onTertiaryFixedVariant = tertiary(30),
        )
    }
}

// These are Android seeds. The persisted color names still mean the same thing on every client.
private val palettes = mapOf(
    ListTone.BLUE to Palette(0x487BB2), ListTone.CORAL to Palette(0xB85563),
    ListTone.ORANGE to Palette(0xBF7252), ListTone.YELLOW to Palette(0xB89B4C),
    ListTone.GREEN to Palette(0x518062), ListTone.TEAL to Palette(0x298D88),
    ListTone.LIME to Palette(0x849C4D), ListTone.PLUM to Palette(0x8A6BB4),
    ListTone.PINK to Palette(0xAD6292), ListTone.OLIVE to Palette(0x85824E),
    ListTone.GRAPHITE to Palette(0x77777A), ListTone.NAVY to Palette(0x51658C),
)

internal fun smartListTone(view: String): ListTone = when (view) {
    TaskViews.myDay -> ListTone.ORANGE // sunrise terracotta
    TaskViews.important -> ListTone.PINK
    TaskViews.planned -> ListTone.BLUE
    TaskViews.all -> ListTone.PLUM
    TaskViews.completed -> ListTone.GREEN
    else -> ListTone.DEFAULT
}

internal fun listAccent(tone: ListTone, mode: ListColorMode, colors: ColorScheme): ListAccent {
    if (mode == ListColorMode.MATERIAL_YOU) return ListAccent(colors.primary, colors.onPrimary, colors.primaryContainer, colors.onPrimaryContainer)
    val palette = paletteFor(tone)
    return if (colors.isDark()) palette.darkMark else palette.lightMark
}

private fun paletteFor(tone: ListTone) = palettes.getValue(if (tone == ListTone.DEFAULT) ListTone.BLUE else tone)
// Explicit in-app Light/Dark can differ from the system.
private fun ColorScheme.isDark() = surface.luminance() < onSurface.luminance()

internal fun listColorScheme(tone: ListTone, mode: ListColorMode, deviceScheme: ColorScheme): ColorScheme =
    if (mode == ListColorMode.MATERIAL_YOU) deviceScheme
    else paletteFor(tone).let { if (deviceScheme.isDark()) it.dark else it.light }

@Composable
internal fun ListColorTheme(board: TaskBoard, view: String, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val tone = board.collection(view)?.tone ?: smartListTone(view)
    MaterialTheme(colorScheme = listColorScheme(tone, board.listColorMode, colors), content = content)
}

@Composable
internal fun DestinationMark(accent: ListAccent, icon: Int, emoji: String = "", compact: Boolean = false) {
    Surface(shape = if (compact) MaterialTheme.shapes.small else MaterialTheme.shapes.medium,
        color = accent.container, contentColor = accent.onContainer) {
        Box(Modifier.size(if (compact) 32.dp else 40.dp), contentAlignment = Alignment.Center) {
            if (emoji.isEmpty()) Glyph(icon, Modifier.size(if (compact) 20.dp else 24.dp))
            else Text(emoji, maxLines = 1)
        }
    }
}


private fun toneName(tone: ListTone): Int = when (tone) {
    ListTone.DEFAULT -> R.string.default_value
    ListTone.BLUE -> R.string.blue
    ListTone.CORAL -> R.string.list_red
    ListTone.ORANGE -> R.string.list_orange
    ListTone.YELLOW -> R.string.list_yellow
    ListTone.GREEN -> R.string.green
    ListTone.TEAL -> R.string.list_teal
    ListTone.LIME -> R.string.list_lime
    ListTone.PLUM -> R.string.list_purple
    ListTone.PINK -> R.string.list_pink
    ListTone.OLIVE -> R.string.list_olive
    ListTone.GRAPHITE -> R.string.list_graphite
    ListTone.NAVY -> R.string.list_navy
}

@Composable
internal fun ListColorPicker(tone: ListTone, mode: ListColorMode, choose: (ListTone) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val swatch: @Composable (ListTone) -> Unit = { value ->
        Surface(modifier = Modifier.size(20.dp), shape = CircleShape,
            color = listAccent(value, ListColorMode.LIST_COLORS, colors).ink) {}
    }
    Box {
        OutlinedButton(onClick = { expanded = true }) {
            swatch(tone)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.selected_list_color, stringResource(toneName(tone))))
            Glyph(R.drawable.ic_expand, Modifier.size(20.dp))
        }
        DropdownMenu(expanded, { expanded = false }, modifier = Modifier.heightIn(max = 360.dp)) {
            (listOf(ListTone.DEFAULT) + palettes.keys).forEach { value ->
                DropdownMenuItem(text = { Text(stringResource(toneName(value))) }, leadingIcon = { swatch(value) },
                    trailingIcon = { if (value == tone) Glyph(R.drawable.ic_done, label = stringResource(R.string.color_selected)) },
                    onClick = { choose(value); expanded = false })
            }
        }
    }
    if (mode == ListColorMode.MATERIAL_YOU) Text(stringResource(R.string.saved_list_color_hint),
        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
}
