package com.univera.wintodo

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun SyncStatusCard(title: String, detail: String, modifier: Modifier = Modifier, footer: (@Composable ColumnScope.() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainer, contentColor = colors.onSurface) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = MaterialTheme.shapes.medium, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
                    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { Glyph(R.drawable.ic_cloud_sync) }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                    Text(detail, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
            footer?.invoke(this)
        }
    }
}

@Composable
internal fun SyncActionRow(label: String, icon: Int, enabled: Boolean, action: () -> Unit) {
    Surface(onClick = action, enabled = enabled, shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().semantics { role = Role.Button }) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).heightIn(min = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph(icon, Modifier.size(20.dp)); Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Glyph(R.drawable.ic_forward, Modifier.size(20.dp))
        }
    }
}

@Composable
internal fun AccountChoices(enabled: Boolean, cloud: () -> Unit, custom: () -> Unit) {
    Text(stringResource(R.string.dav_choice_hint), style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    AccountChoice(R.string.dav_cloud_name,if (managedSyncAvailable) R.string.dav_cloud_description
        else R.string.dav_cloud_description_unavailable,R.drawable.ic_cloud_sync,
        hosted = true,enabled,cloud)
    AccountChoice(R.string.dav_custom_server,R.string.dav_custom_description,R.drawable.ic_server,
        hosted = false,enabled,custom)
}

@Composable
private fun AccountChoice(title: Int, description: Int, icon: Int, hosted: Boolean, enabled: Boolean, select: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = select,enabled = enabled,shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
        color = if (hosted) colors.primaryContainer else colors.surfaceContainer,
        contentColor = if (hosted) colors.onPrimaryContainer else colors.onSurface) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = MaterialTheme.shapes.medium,
                color = if (hosted) colors.primary else colors.secondaryContainer,
                contentColor = if (hosted) colors.onPrimary else colors.onSecondaryContainer) {
                Box(Modifier.size(48.dp),contentAlignment = Alignment.Center) { Glyph(icon) }
            }
            Column(Modifier.weight(1f),verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(title),style = MaterialTheme.typography.titleMedium)
                Text(stringResource(description),style = MaterialTheme.typography.bodyMedium)
            }
            Glyph(R.drawable.ic_forward)
        }
    }
}
