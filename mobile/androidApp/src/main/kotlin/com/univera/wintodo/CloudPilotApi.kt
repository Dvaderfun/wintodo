package com.univera.wintodo

import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.RequestBody.Companion.toRequestBody

private val accountId = Regex("acc_[0-9a-f]{32}")
private val deviceId = Regex("dev_[0-9a-f]{32}")
private val random = SecureRandom()
private fun base64(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
private fun nonce() = base64(ByteArray(32).also(random::nextBytes))
private fun safe(text: String, max: Int) = text.isNotEmpty() && text.length <= max && text.none(Char::isISOControl)
private fun JsonObject.field(key: String) = getValue(key).jsonPrimitive.let { check(it.isString); it.content }
private fun https(value: String) = value.toHttpUrl().also {
    require(it.scheme == "https" && it.username.isEmpty() && it.password.isEmpty() && it.query == null && it.fragment == null)
}
private fun sameOrigin(a: HttpUrl, b: HttpUrl) = a.scheme == b.scheme && a.host == b.host && a.port == b.port

internal val CLOUD_CALLBACK = BuildConfig.APPLICATION_ID + "://oauth/cloud"
internal val cloudRegistration: CloudPilotConfig? by lazy {
    BuildConfig.CLOUD_ISSUER.takeIf { it.isNotEmpty() }?.let {
        CloudPilotConfig(it,BuildConfig.CLOUD_CLIENTID,BuildConfig.CLOUD_SCOPE,BuildConfig.CLOUD_ORIGIN)
    }
}
internal class CloudPilotConfig(val issuer: String, val clientId: String, val scope: String, origin: String) {
    val broker = https(issuer)
    val service = https(origin)
    val direct = issuer == origin.trimEnd('/') && scope == "CloudSync.Access"
    val davEndpoint get() = service.resolve("/dav/")!!.toString()
    init {
        require(service.encodedPath == "/" && safe(clientId,256) && safe(scope,512))
        require(' ' !in clientId && ' ' !in scope)
    }
}

internal enum class CloudAccess { TRIAL_AVAILABLE, TRIAL_ACTIVE, PAID_ACTIVE, EXPIRED }
internal data class CloudStatus(val account: String, val access: CloudAccess, val until: Instant?, val displayName: String? = null)
internal fun cloudPresentationName(value: String?): String? {
    if (value == null || value.any { it.isISOControl() || it == '\u061c' || it in '\u200e'..'\u200f' ||
            it in '\u2028'..'\u202e' || it in '\u2066'..'\u2069' }) return null
    return value.trim().takeIf { it.length in 1..128 }
}

internal class CloudToken(val access: String, val displayName: String?)
// Deliberately no data class / toString for objects that carry a verifier or credential.
internal class CloudSignIn(val browser: HttpUrl, val tokenUrl: HttpUrl, val state: String, val verifier: String) {
    fun callback(uri: URI): Map<String,String>? = runCatching {
        if (uri.scheme != BuildConfig.APPLICATION_ID || uri.rawAuthority != "oauth" ||
            uri.rawPath != "/cloud" || uri.rawFragment != null) return null
        val query = uri.rawQuery ?: return null
        if (query.length > 8192) return null
        val fields = mutableMapOf<String,String>()
        for (part in query.split('&')) {
            val k = URLDecoder.decode(part.substringBefore('='),"UTF-8")
            val v = URLDecoder.decode(part.substringAfter('=',""),"UTF-8")
            if (fields.put(k,v) != null) return null
        }
        fields.takeIf { it["state"] == state }
    }.getOrNull()
}
internal class CloudDevice(val id: String, val password: String)
internal data class CloudDeviceInfo(val id: String, val created: Instant)
internal class CloudHttpError(val status: Int) : Exception("Cloud service rejected the request")

/** Pilot account and OAuth traffic never follows redirects or accepts origins from an Android Intent. */
internal class CloudPilotApi(val config: CloudPilotConfig, transport: OkHttpClient = OkHttpClient()) {
    private val http = transport.newBuilder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).authenticator(Authenticator.NONE).proxyAuthenticator(Authenticator.NONE)
        .cache(null).connectTimeout(10,TimeUnit.SECONDS).callTimeout(25,TimeUnit.SECONDS).build()

    private suspend fun json(request: Request, status: Int): JsonObject = withContext(Dispatchers.IO) {
        http.newCall(request).execute().use { answer ->
            if (answer.code != status) throw CloudHttpError(answer.code)
            if (status == 204) return@use JsonObject(emptyMap())
            val source = answer.body.source()
            check(!source.request(256 * 1024L + 1))
            Json.parseToJsonElement(source.readByteArray().decodeToString(throwOnInvalidSequence = true)).jsonObject
        }
    }

    suspend fun begin(): CloudSignIn {
        val discovery = if (config.direct) "oauth-authorization-server" else "openid-configuration"
        val metadataUrl = config.issuer.trimEnd('/') + "/.well-known/" + discovery
        val doc = json(Request.Builder().url(metadataUrl).get().build(),200)
        check(doc.field("issuer") == config.issuer)
        if (config.direct) {
            check(doc.field("authorization_endpoint") == config.issuer + "/authorize" &&
                doc.field("token_endpoint") == config.issuer + "/token")
            for ((key, expected) in mapOf("response_types_supported" to "code",
                "grant_types_supported" to "authorization_code","code_challenge_methods_supported" to "S256",
                "token_endpoint_auth_methods_supported" to "none","scopes_supported" to config.scope)) {
                check(JsonPrimitive(expected) in doc.getValue(key).jsonArray)
            }
        }
        val authorize = https(doc.field("authorization_endpoint"))
        val token = https(doc.field("token_endpoint"))
        check(sameOrigin(config.broker,authorize) && sameOrigin(config.broker,token))
        val state = nonce(); val verifier = nonce()
        val challenge = base64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
        val url = authorize.newBuilder().addQueryParameter("response_type","code")
            .addQueryParameter("client_id",config.clientId).addQueryParameter("redirect_uri",CLOUD_CALLBACK)
            .addQueryParameter("scope",config.scope).addQueryParameter("state",state)
            .addQueryParameter("code_challenge",challenge).addQueryParameter("code_challenge_method","S256").build()
        return CloudSignIn(url,token,state,verifier)
    }

    suspend fun exchange(signIn: CloudSignIn, callback: URI): CloudToken {
        val fields = checkNotNull(signIn.callback(callback))
        check("error" !in fields && (fields["iss"] == null || fields["iss"] == config.issuer))
        val code = fields.getValue("code").also { check(safe(it,4096)) }
        val form = FormBody.Builder().add("grant_type","authorization_code").add("client_id",config.clientId)
            .add("code",code).add("redirect_uri",CLOUD_CALLBACK).add("code_verifier",signIn.verifier).build()
        val result = json(Request.Builder().url(signIn.tokenUrl).post(form).build(),200)
        check(result.field("token_type").equals("Bearer",true))
        val name = (result["display_name"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        return CloudToken(result.field("access_token").also { check(safe(it,32768) && ' ' !in it) },cloudPresentationName(name))
    }

    private suspend fun account(method: String, path: String, token: String, expected: Int): JsonObject {
        val request = Request.Builder().url(config.service.resolve("/v1/account$path")!!)
            .header("Authorization","Bearer $token")
            .method(method,if (method == "POST") ByteArray(0).toRequestBody() else null).build()
        return json(request,expected)
    }
    suspend fun register(token: String) = account("POST","",token,200).field("account_id").also { check(accountId.matches(it)) }
    suspend fun status(token: String, owner: String, startTrial: Boolean = false): CloudStatus {
        val result = if (startTrial) account("POST","/trial",token,200) else account("GET","/status",token,200)
        if (result.field("account_id") != owner) throw CloudAccountMismatch()
        val access = CloudAccess.valueOf(result.field("state").uppercase(java.util.Locale.ROOT))
        val until = result["access_until"]?.jsonPrimitive?.contentOrNull?.let(Instant::parse)
        check((access == CloudAccess.TRIAL_ACTIVE || access == CloudAccess.PAID_ACTIVE) == (until != null))
        return CloudStatus(owner,access,until)
    }
    suspend fun issue(token: String, owner: String): CloudDevice {
        val grant = account("POST","/devices",token,201)
        check(grant.field("account_id") == owner)
        return CloudDevice(grant.field("device_id").also { check(deviceId.matches(it)) },
            grant.field("password").also { check(safe(it,4096)) })
    }
    suspend fun revoke(token: String, id: String) {
        require(deviceId.matches(id))
        account("DELETE","/devices/$id",token,204)
    }
    suspend fun devices(token: String): List<CloudDeviceInfo> {
        val entries = account("GET","/devices",token,200).getValue("devices").jsonArray
        check(entries.size <= 8)
        val seen = mutableSetOf<String>()
        return entries.map { entry ->
            CloudDeviceInfo(entry.jsonObject.field("id").also { check(deviceId.matches(it)) },
                Instant.parse(entry.jsonObject.field("created_at"))).also { check(seen.add(it.id)) }
        }
    }
}
