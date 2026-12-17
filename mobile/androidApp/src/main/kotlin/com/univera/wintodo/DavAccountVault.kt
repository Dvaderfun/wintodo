package com.univera.wintodo

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.sync.Mutex

// Multiple activities share a vault. Serialize read/modify/write and binding changes as one operation.
internal val davAccountChanges = Mutex()

// Do not generate a data-class toString containing the password.
internal class DavLogin(val endpoint: String, val username: String, val password: String, val managedDevice: String? = null, val displayName: String? = null) {
    val id: String = MessageDigest.getInstance("SHA-256")
        .digest((endpoint + "\u0000" + username).toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    val host: String get() = URI(endpoint).authority
    fun canSyncWith(registeredDavEndpoint: String?) = managedDevice == null || endpoint == registeredDavEndpoint

    fun withDisplayName(name: String?) = DavLogin(endpoint, username, password, managedDevice,
        if (managedDevice == null) null else cloudPresentationName(name))

    companion object {
        fun fromInput(server: String, user: String, password: String, device: String? = null): DavLogin {
            val uri = URI(server.trim()).normalize()
            val name = user.trim()
            require(uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() && uri.rawUserInfo == null &&
                uri.rawQuery == null && uri.rawFragment == null && uri.port in -1..65535 && uri.port != 0)
            require(name.isNotEmpty() && name.length <= 512 && ':' !in name && name.none(Char::isISOControl))
            require(password.isNotEmpty() && password.length <= 4096 && password.none(Char::isISOControl))
            require(server.length <= 4096)
            val port = if (uri.port == -1 || uri.port == 443) "" else ":${uri.port}"
            val endpoint = "https://${uri.host.lowercase()}$port${uri.rawPath.orEmpty().trimEnd('/')}/"
            require(device == null || device.matches(Regex("dev_[0-9a-f]{32}")))
            return DavLogin(endpoint, name, password, device)
        }
    }
}

/** Android Keystore holds the non-exportable key; only authenticated ciphertext goes in noBackupFilesDir. */
internal class DavAccountVault(context: Context) {
    // Cosmetic labels stay on this installation; legacy clients can still read the unchanged credential vault.
    private val labels = context.getSharedPreferences("dav-display-labels", Context.MODE_PRIVATE)
    private val file = AtomicFile(File(context.noBackupFilesDir, "dav-accounts.v1"))
    private fun key(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias = "wintodo.caldav.accounts.v1"
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        if (!create) throw IOException("Account key unavailable")
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
        }.generateKey()
    }
    fun read(): List<DavLogin> {
        val input = try { file.openRead() } catch (e: FileNotFoundException) {
            // Absence after device restore is normal. An inaccessible directory or unknown file
            // status is not proof of absence and must not detach functioning calendar bindings.
            val base = file.baseFile.toPath()
            if (Files.isDirectory(base.parent) && Files.notExists(base) &&
                Files.notExists(base.resolveSibling("${base.fileName}.bak"))) return emptyList()
            throw e
        }
        val bytes = input.use {
            if (input.channel.size() !in 30L..(1024L * 1024)) throw IOException("Invalid account file")
            input.readBytes()
        }
        return DavVaultFormat.decode(bytes, key(create = false)).map { login ->
            if (login.managedDevice == null) login else login.withDisplayName(labels.getString(login.id, null))
        }
    }
    fun write(accounts: List<DavLogin>) {
        val bytes = DavVaultFormat.encode(accounts, key(create = true))
        val out = file.startWrite()
        try { out.write(bytes); file.finishWrite(out) }
        catch (e: Exception) { file.failWrite(out); throw e }
        // A cosmetic write is independent of the successfully committed device credential.
        labels.edit().apply {
            clear()
            for (login in accounts) if (login.managedDevice != null && login.displayName != null)
                putString(login.id, login.displayName)
        }.apply()
    }
}

internal object DavVaultFormat {
    fun encode(accounts: List<DavLogin>, key: SecretKey): ByteArray {
        require(accounts.size <= 64)
        val version: Byte = if (accounts.any { it.managedDevice != null }) 2 else 1
        val plain = ByteArrayOutputStream().apply {
            DataOutputStream(this).use { d ->
                d.writeInt(accounts.size)
                accounts.forEach {
                    d.writeUTF(it.endpoint); d.writeUTF(it.username); d.writeUTF(it.password)
                    if (version == 2.toByte()) d.writeUTF(it.managedDevice.orEmpty())
                }
            }
        }.toByteArray()
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
            check(cipher.iv.size == 12)
            if (version == 2.toByte()) cipher.updateAAD(byteArrayOf(version))
            return byteArrayOf(version) + cipher.iv + cipher.doFinal(plain)
        } finally { plain.fill(0) }
    }
    fun decode(bytes: ByteArray, key: SecretKey): List<DavLogin> {
        require(bytes.size >= 30 && bytes[0].toInt() in 1..2)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 1, 12))
            if (bytes[0] == 2.toByte()) updateAAD(byteArrayOf(bytes[0]))
        }
        val plain = cipher.doFinal(bytes, 13, bytes.size - 13)
        try {
            return DataInputStream(ByteArrayInputStream(plain)).use { d ->
                val count = d.readInt()
                require(count in 0..64)
                List(count) { DavLogin.fromInput(d.readUTF(), d.readUTF(), d.readUTF(),
                    if (bytes[0] == 2.toByte()) d.readUTF().ifEmpty { null } else null) }.also { require(d.available() == 0) }
            }
        } finally { plain.fill(0) }
    }
}
