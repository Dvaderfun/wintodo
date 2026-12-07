package com.univera.wintodo

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.univera.wintodo.shared.DavLocalList
import com.univera.wintodo.shared.DiscoveredDavCalendar

private sealed class ListChoice(val id: String, val name: String) {
    class Server(calendar: DiscoveredDavCalendar, val needsAddress: Boolean) : ListChoice(calendar.url, calendar.name)
    class Phone(list: DavLocalList) : ListChoice(list.id, list.name) {
        val count = list.taskCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
}

@Composable
internal fun DavListActivity(label: String) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
internal fun DavListChoices(server: List<DiscoveredDavCalendar>, phone: List<DavLocalList>, subscribed: Set<String>,
    selected: Set<String>, publish: Set<String>, enabled: Boolean, publishing: String?,
    chooseServer: (String, Boolean) -> Unit, choosePhone: (String, Boolean) -> Unit) {
    val rows = remember(server, phone) {
        val names = server.groupingBy { it.name }.eachCount()
        (server.map { ListChoice.Server(it, names.getValue(it.name) > 1) } + phone.map { ListChoice.Phone(it) })
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (row in rows) key(row is ListChoice.Phone, row.id) {
            val linked = row is ListChoice.Server && row.id in subscribed
            val checked = linked || when (row) {
                is ListChoice.Server -> row.id in selected
                is ListChoice.Phone -> row.id in publish
            }
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.fillMaxWidth().toggleable(checked, enabled = enabled && !linked, role = Role.Checkbox) { value ->
                    when (row) {
                        is ListChoice.Server -> chooseServer(row.id, value)
                        is ListChoice.Phone -> choosePhone(row.id, value)
                    }
                }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        when (row) {
                            is ListChoice.Phone -> {
                                Text(pluralStringResource(R.plurals.dav_publish_count, row.count, row.name, row.count))
                                Text(stringResource(R.string.dav_only_on_phone), style = MaterialTheme.typography.bodySmall)
                                if (publishing == row.id) DavListActivity(stringResource(R.string.dav_publishing_list))
                            }
                            is ListChoice.Server -> {
                                Text(row.name)
                                Text(stringResource(if (linked) R.string.dav_already_linked else R.string.dav_on_server),
                                    style = MaterialTheme.typography.bodySmall)
                                if (row.needsAddress) Text(row.id, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    Checkbox(checked, onCheckedChange = null)
                }
            }
        }
    }
}
