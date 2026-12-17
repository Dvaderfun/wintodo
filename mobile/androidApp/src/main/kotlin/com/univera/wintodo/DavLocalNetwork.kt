package com.univera.wintodo

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import java.net.URI
import java.net.URISyntaxException

// A hint for the permission UI only. No hostname lookup or change to the HTTPS trust policy.
internal fun looksLikeLanServer(server: String): Boolean {
    val host = try { URI(server.trim()).takeIf { it.scheme.equals("https", true) }?.host }
        catch (_: URISyntaxException) { null }
    val name = host?.lowercase()?.removeSurrounding("[", "]")?.trimEnd('.') ?: return false
    if (':' in name) return name.startsWith("fd") || name.startsWith("fc") ||
        name.startsWith("fe8") || name.startsWith("fe9") || name.startsWith("fea") || name.startsWith("feb")
    if ('.' !in name || name.endsWith(".local") || name.endsWith(".home.arpa")) return true
    val ip = name.split('.').map { it.toIntOrNull()?.takeIf { number -> number in 0..255 } ?: return false }
    return ip.size == 4 && (ip[0] == 10 || ip[0] == 192 && ip[1] == 168 ||
        ip[0] == 172 && ip[1] in 16..31 || ip[0] == 169 && ip[1] == 254)
}

@Composable
internal fun DavLocalNetworkAccess(server: String, connectionFailed: Boolean) {
    if (Build.VERSION.SDK_INT < 37 || (!connectionFailed && !remember(server) { looksLikeLanServer(server) })) return
    val context = LocalContext.current
    val permission = Manifest.permission.ACCESS_LOCAL_NETWORK
    fun allowed() = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(allowed()) }
    var denied by rememberSaveable { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; denied = !it }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { granted = allowed() }
    if (!granted) {
        Text(stringResource(R.string.dav_lan_hint), style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = {
            if (denied) settings.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            else request.launch(permission)
        }) { Text(stringResource(if (denied) R.string.dav_lan_settings else R.string.dav_lan_allow)) }
    }
}
