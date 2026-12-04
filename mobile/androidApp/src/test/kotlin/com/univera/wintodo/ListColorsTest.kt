package com.univera.wintodo

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.univera.wintodo.shared.ListColorMode
import com.univera.wintodo.shared.ListTone
import com.univera.wintodo.shared.TaskViews
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ListColorsTest {
    @Test fun everyListColorIsReadableOnItsSurfacesAndButtonsInBothThemes() {
        fun contrast(a: Color, b: Color): Float {
            val x = a.luminance()
            val y = b.luminance()
            return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
        }
        for (device in listOf(lightColorScheme(), darkColorScheme())) for (tone in ListTone.entries) {
            val scheme = listColorScheme(tone, ListColorMode.LIST_COLORS, device)
            val mark = listAccent(tone, ListColorMode.LIST_COLORS, device)
            assertEquals(ListAccent(scheme.primary, scheme.onPrimary, scheme.primaryContainer, scheme.onPrimaryContainer), mark)
            for ((foreground, background) in listOf(
                scheme.primary to scheme.surface, scheme.primary to scheme.surfaceContainerHigh,
                scheme.onPrimary to scheme.primary, scheme.onPrimaryContainer to scheme.primaryContainer,
                scheme.onSecondary to scheme.secondary, scheme.onSecondaryContainer to scheme.secondaryContainer,
                scheme.onTertiaryContainer to scheme.tertiaryContainer,
                scheme.onSurface to scheme.surfaceContainerHigh, scheme.onSurfaceVariant to scheme.surfaceContainerHigh,
                scheme.inverseOnSurface to scheme.inverseSurface, scheme.inversePrimary to scheme.inverseSurface,
                scheme.onErrorContainer to scheme.errorContainer,
            )) {
                assertTrue(contrast(foreground, background) >= 4.5f, "$tone: $foreground on $background")
            }
        }
    }

    @Test fun materialYouUsesTheProvidedSchemeEvenOnAListWithAnExplicitColor() {
        val scheme = lightColorScheme(primary = Color(0xFF594D9C), onPrimary = Color.White,
            primaryContainer = Color(0xFFE7DFFF), onPrimaryContainer = Color(0xFF201059))
        val expected = ListAccent(scheme.primary, scheme.onPrimary, scheme.primaryContainer, scheme.onPrimaryContainer)
        assertSame(scheme, listColorScheme(ListTone.ORANGE, ListColorMode.MATERIAL_YOU, scheme))
        assertEquals(expected, listAccent(ListTone.ORANGE, ListColorMode.MATERIAL_YOU, scheme))
    }

    @Test fun listBackgroundCardsAndTonalButtonsBelongToTheListRegardlessOfWallpaper() {
        val warm = smartListTone(TaskViews.myDay)
        for (device in listOf(lightColorScheme(), darkColorScheme())) {
            val otherWallpaper = device.copy(surface = device.surface.copy(red = .5f),
                secondaryContainer = Color.Magenta, inversePrimary = Color.Cyan)
            val day = listColorScheme(warm, ListColorMode.LIST_COLORS, device)
            assertSame(day, listColorScheme(warm, ListColorMode.LIST_COLORS, otherWallpaper))
            val teal = listColorScheme(ListTone.TEAL, ListColorMode.LIST_COLORS, device)
            assertNotEquals(teal.surface, day.surface)
            assertNotEquals(teal.surfaceContainerHigh, day.surfaceContainerHigh)
            assertNotEquals(teal.secondaryContainer, day.secondaryContainer)
            assertNotEquals(teal.inversePrimary, day.inversePrimary)
            assertEquals(teal.errorContainer, day.errorContainer)
        }
    }
}
