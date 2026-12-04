package com.univera.wintodo

import javax.crypto.AEADBadTagException
import javax.crypto.KeyGenerator
import kotlin.test.*

class DavAccountVaultTest {
    private fun key() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    @Test fun encryptedAccountsRequireTheOriginalKeyAndRejectTampering() {
        val secret = "fixture-only-do-not-store-in-plain"
        val record = DavLogin.fromInput("https://CAL.example:443/remote.php/dav", " alice ", secret)
        val device = key()
        val bytes = DavVaultFormat.encode(listOf(record), device)
        assertFalse(bytes.toString(Charsets.ISO_8859_1).contains(secret))
        val read = DavVaultFormat.decode(bytes, device).single()
        assertEquals("https://cal.example/remote.php/dav/", read.endpoint)
        assertEquals("alice", read.username)
        assertEquals(secret, read.password)
        assertEquals(record.id, DavLogin.fromInput(read.endpoint, "alice", "replacement").id)
        assertFailsWith<AEADBadTagException> { DavVaultFormat.decode(bytes, key()) }
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        assertFailsWith<AEADBadTagException> { DavVaultFormat.decode(bytes, device) }
    }

    @Test fun accountIdentityIncludesServerPathAndUsernameAndRequiresHttps() {
        fun login(url: String, name: String = "alice") = DavLogin.fromInput(url, name, "fixture")
        val alice = login("https://dav.example/users/a/")
        assertNotEquals(alice.id, login("https://dav.example/users/b/").id)
        assertNotEquals(alice.id, login(alice.endpoint, "bob").id)
        for (url in listOf("http://dav.example/", "https://name@dav.example/", "https://dav.example/?token=value",
                "https://dav.example/#private", "https://dav.example:0/")) {
            assertFails { login(url) }
        }
    }

    @Test fun managedDeviceMetadataSharesTheEncryptedVaultWithoutChangingByoFormatOrAccountIdentity() {
        val device = key()
        val local = DavLogin.fromInput("https://dav.example/","alice","old")
        val cloud = DavLogin.fromInput("https://cloud.example/dav/","acc_fixture","secret","dev_" + "1".repeat(32))
        val legacy = DavVaultFormat.encode(listOf(local),device)
        assertEquals(1,legacy.first().toInt())
        assertNull(DavVaultFormat.decode(legacy,device).single().managedDevice)
        val managed = DavVaultFormat.encode(listOf(local,cloud),device)
        assertEquals(2,managed.first().toInt())
        val roundTrip = DavVaultFormat.decode(managed,device)
        assertNull(roundTrip[0].managedDevice); assertEquals(cloud.managedDevice,roundTrip[1].managedDevice)
        assertEquals(cloud.id,DavLogin.fromInput(cloud.endpoint,cloud.username,"replacement").id)
        managed[0] = 1
        assertFails { DavVaultFormat.decode(managed,device) }
    }
}
