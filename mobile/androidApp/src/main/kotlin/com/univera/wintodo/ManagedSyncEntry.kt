package com.univera.wintodo

import android.content.Intent
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.*

internal class ManagedCloudViewModel(val expectedOwner: String?) : ViewModel() {
    var busy by mutableStateOf(false); private set
    var browserOpen by mutableStateOf(false); private set
    var status by mutableStateOf<CloudStatus?>(null); private set
    var error by mutableIntStateOf(0); private set
    var replace by mutableStateOf(false); private set
    var retryLists by mutableStateOf(false); private set
    var devices by mutableStateOf<List<CloudDeviceInfo>?>(null); private set
    var thisDevice by mutableStateOf<String?>(null); private set
    private var action: Job? = null
    private var session: CloudPilotSession? = null
    private var generation = 0

    private fun run(step: CloudStep, block: suspend CloudAttempt.() -> Unit) {
        if (busy) return
        val current = ++generation
        busy = true; error = 0; replace = false; retryLists = false
        action = viewModelScope.launch {
            val attempt = CloudAttempt(step)
            try { attempt.block() }
            catch (e: TimeoutCancellationException) { if (generation == current) error = R.string.cloud_signin_interrupted }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (generation != current) return@launch
                val problem = cloudProblem(attempt.step, e)
                if (BuildConfig.DEBUG) Log.w("WintodoCloud", problem.diagnostic)
                error = problem.label
                replace = error == R.string.cloud_replace_hint
                retryLists = attempt.step == CloudStep.LISTS || attempt.step == CloudStep.ISSUE_DEVICE ||
                    attempt.step == CloudStep.SAVE_DEVICE
            } finally { if (generation == current) { busy = false; browserOpen = false } }
        }
    }
    fun cancel() { if (browserOpen) { action?.cancel(); error = R.string.cloud_signin_interrupted } }
    fun leave() {
        generation++; action?.cancel(); action = null; session = null
        status = null; devices = null; thisDevice = null
        replace = false; retryLists = false; error = 0; browserOpen = false; busy = false
    }
    fun signIn(api: CloudPilotApi, dav: DavAccounts, launch: (String) -> Unit) = run(CloudStep.SIGN_IN) {
        status = null; devices = null; thisDevice = null
        val current = CloudPilotSession(api,dav::storedCloudLogin,dav::saveCloudLogin)
        session = current
        val flow = api.begin()
        browserOpen = true
        val result = try { CloudRedirects.await(flow) { launch(flow.browser.toString()) } }
            finally { if (session === current) browserOpen = false }
        if (flow.callback(result)?.containsKey("error") == true) { error = R.string.cloud_signin_interrupted; return@run }
        status = current.signIn(flow,result,expectedOwner)
        connectIfActive(current,dav)
    }
    fun trial(dav: DavAccounts) = run(CloudStep.TRIAL) {
        val current = checkNotNull(session)
        status = current.startTrial()
        connectIfActive(current,dav)
    }
    private suspend fun CloudAttempt.connectIfActive(current: CloudPilotSession,dav: DavAccounts) {
        if (status?.access in setOf(CloudAccess.TRIAL_ACTIVE,CloudAccess.PAID_ACTIVE)) {
            openCurrent(dav,current,checkingAccess = expectedOwner != null)
        }
    }
    private suspend fun CloudAttempt.openCurrent(dav: DavAccounts, current: CloudPilotSession,
        checkingAccess: Boolean = false, replaceDevice: Boolean = false) {
        val login = current.credential(replaceDevice, this)
        currentCoroutineContext().ensureActive() // A newly issued password is saved even if the user closed the page.
        step = CloudStep.LISTS
        dav.openCloudLists(login, checkingAccess = checkingAccess)
    }
    fun chooseLists(dav: DavAccounts) = run(CloudStep.READ_DEVICE) { openCurrent(dav,checkNotNull(session)) }
    fun reconnect(dav: DavAccounts) = run(CloudStep.READ_DEVICE) {
        openCurrent(dav,checkNotNull(session),checkingAccess = expectedOwner != null,replaceDevice = true)
    }
    fun manage() = run(CloudStep.READ_DEVICE) {
        val current = checkNotNull(session)
        devices = null; thisDevice = null
        thisDevice = current.thisPhone()?.managedDevice
        step = CloudStep.MANAGE_DEVICES
        devices = current.devices()
    }
    fun remove(dav: DavAccounts, id: String) = run(CloudStep.MANAGE_DEVICES) {
        val current = checkNotNull(session)
        devices = null
        current.revoke(id)?.let { dav.forgetLogin(it.id,id); thisDevice = null }
        devices = current.devices()
    }
}

internal val managedSyncAvailable get() = cloudRegistration != null

/** Stays with the Cloud route through rotation and list review. Leaving the route ends the account session. */
@Composable internal fun rememberManagedCloudController(expectedOwner: String?): ManagedCloudViewModel {
    val activity = LocalActivity.current as ComponentActivity
    val control = remember(activity,expectedOwner) {
        ViewModelProvider.create(activity,viewModelFactory { initializer { ManagedCloudViewModel(expectedOwner) } })[
            "WintodoCloud:" + (expectedOwner ?: "add"),ManagedCloudViewModel::class]
    }
    DisposableEffect(control,activity) { onDispose { if (!activity.isChangingConfigurations) control.leave() } }
    return control
}

@Composable internal fun ManagedSyncEntry(dav: DavAccounts, control: ManagedCloudViewModel?, done: () -> Unit) {
    val registration = cloudRegistration
    if (control == null || registration == null) {
        Text(stringResource(R.string.cloud_unavailable),style = MaterialTheme.typography.bodyLarge)
        return
    }
    val api = remember(registration) { CloudPilotApi(registration) }
    val context = LocalContext.current
    ConfiguredCloudAccount(dav,api,control,done) { context.startActivity(it) }
}

@Composable internal fun ConfiguredCloudAccount(dav: DavAccounts, api: CloudPilotApi, control: ManagedCloudViewModel,
    done: () -> Unit, openBrowser: (Intent) -> Unit) {
    var confirm by remember(control.status?.account) { mutableStateOf<CloudDeviceInfo?>(null) }
    val status = control.status
    val access = status?.access
    val active = access == CloudAccess.TRIAL_ACTIVE || access == CloudAccess.PAID_ACTIVE
    val connected = dav.entries.firstOrNull {
        it.managed && it.endpoint == api.config.davEndpoint && it.username == status?.account
    }?.lists.orEmpty()
    val until = status?.until?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date.from(it)) }.orEmpty()
    val enabled = !control.busy && !dav.working
    val signIn = { control.signIn(api,dav) { address -> openBrowser(
        Intent(Intent.ACTION_VIEW,address.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)) } }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val title = when {
            control.browserOpen -> R.string.cloud_wait_title
            access == CloudAccess.TRIAL_AVAILABLE -> R.string.cloud_trial_title
            access == CloudAccess.EXPIRED -> R.string.cloud_expired_title
            active -> R.string.cloud_access_title
            else -> R.string.cloud_signin_title
        }
        val detail = if (control.browserOpen) R.string.cloud_wait_hint else when (access) {
            CloudAccess.TRIAL_AVAILABLE -> R.string.cloud_trial_offer
            CloudAccess.TRIAL_ACTIVE -> R.string.cloud_trial_active
            CloudAccess.PAID_ACTIVE -> R.string.cloud_paid_active
            CloudAccess.EXPIRED -> R.string.cloud_expired
            null -> R.string.cloud_pilot_hint
        }
        SyncStatusCard(stringResource(title), stringResource(detail,until), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            val owner = status?.account ?: control.expectedOwner
            val name = status?.displayName ?: dav.entries.firstOrNull { it.managed && it.username == owner &&
                it.endpoint == api.config.davEndpoint }?.displayName
            if (name != null) Text(name, style = MaterialTheme.typography.labelLarge)
            if (active && connected.isNotEmpty()) Text(pluralStringResource(R.plurals.settings_synced_lists,connected.size,connected.size))
        }
        if (control.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (control.error != 0) Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
            Text(stringResource(control.error), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
        }
        if (control.browserOpen) TextButton(onClick = control::cancel) { Text(stringResource(R.string.cloud_cancel)) }
        else {
            val (primaryLabel, action) = when {
                status == null -> R.string.cloud_sign_in to signIn
                control.error == R.string.cloud_session_expired -> R.string.cloud_check_again to signIn
                control.replace -> R.string.cloud_reconnect to { control.reconnect(dav) }
                control.error == R.string.cloud_full -> R.string.cloud_manage to control::manage
                access == CloudAccess.TRIAL_AVAILABLE -> R.string.cloud_start_trial to { control.trial(dav) }
                active && (connected.isEmpty() || control.retryLists) -> R.string.dav_choose_lists to { control.chooseLists(dav) }
                else -> R.string.cloud_back_to_sync to done
            }
            Button(onClick = action, modifier = Modifier.fillMaxWidth(), enabled = enabled) { Text(stringResource(primaryLabel)) }
            if (access == CloudAccess.TRIAL_AVAILABLE) TextButton(onClick = done, enabled = enabled) {
                Text(stringResource(R.string.cloud_not_now))
            }
            if (status != null && (control.replace || control.error == R.string.cloud_access_denied ||
                    control.error == R.string.cloud_trial_error || access == CloudAccess.EXPIRED)
                && primaryLabel != R.string.cloud_check_again)
                SyncActionRow(stringResource(R.string.cloud_check_again), R.drawable.ic_account_manage, enabled, signIn)
            if (status != null && access != CloudAccess.TRIAL_AVAILABLE && primaryLabel != R.string.cloud_manage)
                SyncActionRow(stringResource(R.string.cloud_manage), R.drawable.ic_settings, enabled, control::manage)
            control.devices?.let { devices ->
                Text(stringResource(R.string.cloud_devices_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                if (devices.isEmpty()) Text(stringResource(R.string.cloud_no_devices))
                for (device in devices) {
                    val label = stringResource(R.string.cloud_device_label,device.id.takeLast(8),
                        DateFormat.getDateTimeInstance().format(Date.from(device.created)))
                    Column {
                        Text(if (device.id == control.thisDevice) stringResource(R.string.cloud_this_device) + " · " + label else label)
                        TextButton(onClick = { confirm = device }, enabled = enabled) { Text(stringResource(R.string.cloud_remove)) }
                    }
                }
            }
        }
    }
    confirm?.let { device -> AlertDialog(onDismissRequest = { confirm = null },
        title = { Text(stringResource(R.string.cloud_remove)) },
        text = { Text(stringResource(R.string.cloud_remove_confirm,device.id.takeLast(8))) },
        confirmButton = { TextButton(onClick = { confirm = null; control.remove(dav,device.id) }) { Text(stringResource(R.string.cloud_remove)) } },
        dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(android.R.string.cancel)) } }) }
}
