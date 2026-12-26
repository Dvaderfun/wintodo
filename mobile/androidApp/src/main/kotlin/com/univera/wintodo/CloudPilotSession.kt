package com.univera.wintodo

import java.net.URI
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val deviceGrants = Mutex()
internal class CloudAccountMismatch : Exception()

/** Account access tokens are held in memory only. The DAV engine only ever receives a device password. */
internal class CloudPilotSession(private val api: CloudPilotApi,
    private val saved: suspend (String,String) -> DavLogin?, private val store: suspend (DavLogin) -> Unit) {
    private var bearer: String? = null
    var status: CloudStatus? = null; private set

    suspend fun signIn(flow: CloudSignIn, callback: URI, expectedOwner: String? = null): CloudStatus {
        bearer = null; status = null
        val reply = api.exchange(flow,callback)
        val token = reply.access
        val owner = expectedOwner ?: api.register(token)
        return try { api.status(token,owner).copy(displayName = reply.displayName) }
        catch (e: CloudHttpError) {
            if (expectedOwner != null && e.status == 404) throw CloudAccountMismatch()
            throw e
        }.also { status = it; bearer = token }
    }
    suspend fun startTrial(): CloudStatus {
        val prior = checkNotNull(status)
        check(prior.access == CloudAccess.TRIAL_AVAILABLE)
        return api.status(checkNotNull(bearer),prior.account,startTrial = true).copy(displayName = prior.displayName).also { status = it }
    }
    suspend fun credential(replace: Boolean = false, attempt: CloudAttempt = CloudAttempt(CloudStep.READ_DEVICE)): DavLogin =
        deviceGrants.withLock { acquire(replace, attempt) }
    private suspend fun acquire(replace: Boolean, attempt: CloudAttempt): DavLogin {
        val token = checkNotNull(bearer); val owner = checkNotNull(status)
        check(owner.access == CloudAccess.PAID_ACTIVE || owner.access == CloudAccess.TRIAL_ACTIVE)
        attempt.step = CloudStep.READ_DEVICE
        val previous = saved(api.config.davEndpoint,owner.account)
        val name = owner.displayName ?: previous?.displayName
        if (previous != null && !replace) {
            if (previous.displayName == name) return previous
            // Refresh presentation only after signIn verified the account ID.
            attempt.step = CloudStep.SAVE_DEVICE
            return previous.withDisplayName(name).also { store(it) }
        }
        // Once the server mints a password it cannot display it again. Cancellation or activity
        // recreation must not drop it between the successful response and the secure vault.
        return withContext(NonCancellable) {
            attempt.step = CloudStep.ISSUE_DEVICE
            val device = api.issue(token,owner.account)
            val login = DavLogin.fromInput(api.config.davEndpoint,owner.account,device.password,device.id).withDisplayName(name)
            attempt.step = CloudStep.SAVE_DEVICE
            try { store(login) }
            catch (e: Exception) {
                runCatching { api.revoke(token,device.id) }
                throw e
            }
            if (replace) previous?.managedDevice?.let { runCatching { api.revoke(token,it) } }
            login
        }
    }
    suspend fun devices() = api.devices(checkNotNull(bearer))
    suspend fun thisPhone() = saved(api.config.davEndpoint,checkNotNull(status).account)
    suspend fun revoke(id: String): DavLogin? {
        val owner = checkNotNull(status)
        val login = saved(api.config.davEndpoint,owner.account)
        api.revoke(checkNotNull(bearer),id)
        return login?.takeIf { it.managedDevice == id }
    }
}
