package com.univera.wintodo

import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import com.univera.wintodo.shared.ListColorMode
import com.univera.wintodo.shared.ListTone

/** The default light list palette used by MainActivity, independent of the fixture's wallpaper. */
@Composable internal fun SyncGateTheme(content: @Composable () -> Unit) =
    MaterialExpressiveTheme(colorScheme = listColorScheme(ListTone.DEFAULT, ListColorMode.LIST_COLORS, lightColorScheme()),
        content = content)
