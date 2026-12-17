package com.univera.wintodo

import android.content.ActivityNotFoundException
import android.os.NetworkOnMainThreadException
import com.univera.wintodo.shared.DavFailure
import com.univera.wintodo.shared.DavFailureKind
import java.io.IOException
import java.security.GeneralSecurityException
import javax.net.ssl.SSLException

/** One attempt, including sign-in followed by automatic device setup and list discovery. */
internal enum class CloudStep { SIGN_IN, TRIAL, READ_DEVICE, ISSUE_DEVICE, SAVE_DEVICE, LISTS, MANAGE_DEVICES }
internal class CloudAttempt(var step: CloudStep)

/** Only fixed operation/category names and an HTTP status may reach DEV diagnostics. */
internal class CloudProblem(val label: Int, val diagnostic: String)

internal fun cloudProblem(step: CloudStep, failure: Exception): CloudProblem {
    val fallback = when (step) {
        CloudStep.SIGN_IN -> R.string.cloud_error
        CloudStep.TRIAL -> R.string.cloud_trial_error
        CloudStep.READ_DEVICE, CloudStep.SAVE_DEVICE, CloudStep.ISSUE_DEVICE -> R.string.cloud_device_error
        CloudStep.LISTS -> R.string.cloud_lists_error
        CloudStep.MANAGE_DEVICES -> R.string.cloud_devices_error
    }
    fun problem(label: Int, category: String) = CloudProblem(label, "operation=${step.name} category=$category")
    return when (failure) {
        is CloudAccountMismatch -> problem(R.string.cloud_wrong_account, "ACCOUNT_MISMATCH")
        is ActivityNotFoundException -> problem(R.string.cloud_no_browser, "NO_BROWSER")
        is NetworkOnMainThreadException -> problem(R.string.cloud_client_error, "CLIENT_THREAD")
        is CloudHttpError -> {
            val label = when (failure.status) {
                401 -> R.string.cloud_session_expired
                403 -> R.string.cloud_access_denied
                409 -> if (step == CloudStep.ISSUE_DEVICE) R.string.cloud_full else fallback
                429, in 500..599 -> R.string.dav_server_busy_error
                else -> fallback
            }
            problem(label, "ACCOUNT_HTTP status=${failure.status}")
        }
        is DavFailure -> problem(when (failure.kind) {
            DavFailureKind.AUTHENTICATION -> R.string.cloud_replace_hint
            DavFailureKind.ACCESS_DENIED -> R.string.dav_access_error
            DavFailureKind.INVALID_ADDRESS, DavFailureKind.NOT_FOUND, DavFailureKind.PROTOCOL -> R.string.cloud_discovery_response_error
            DavFailureKind.NETWORK -> R.string.dav_network_error
            DavFailureKind.CERTIFICATE -> R.string.dav_certificate_error
            DavFailureKind.TEMPORARY_SERVER -> R.string.dav_server_busy_error
            DavFailureKind.STORAGE_LIMIT -> R.string.dav_storage_limit_error
        }, "DAV_${failure.kind.name}")
        is SSLException -> problem(R.string.dav_certificate_error, "TLS")
        is IOException -> when (step) {
            CloudStep.READ_DEVICE, CloudStep.SAVE_DEVICE -> problem(R.string.dav_vault_error, "LOCAL_IO")
            // Discovery also reads local bindings; a bare I/O error doesn't identify which read failed.
            CloudStep.LISTS -> problem(R.string.cloud_lists_error, "LIST_IO")
            else -> problem(R.string.dav_network_error, "NETWORK")
        }
        is GeneralSecurityException -> problem(R.string.dav_vault_error, "LOCAL_SECURITY")
        else -> problem(fallback, "UNEXPECTED")
    }
}
