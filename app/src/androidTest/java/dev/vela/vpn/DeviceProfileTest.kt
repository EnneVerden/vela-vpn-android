package dev.vela.vpn

import android.content.Context
import android.content.ContextWrapper
import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.security.SecureRandom

@RunWith(AndroidJUnit4::class)
class DeviceProfileTest {
    @Test fun importValidationAndEncryptedPersistence() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        // Isolate this test from the person's saved profile and both rule lists.
        val context = object : ContextWrapper(app) {
            override fun getSharedPreferences(name: String, mode: Int) = app.getSharedPreferences("device-test-$name", mode)
        }
        val preferences = context.getSharedPreferences("vela", Context.MODE_PRIVATE)
        val random = SecureRandom()
        fun key() = Base64.encodeToString(ByteArray(32).also { random.nextBytes(it) }, Base64.NO_WRAP)
        val secret = key()
        val psk = key()
        val raw = """
            [Interface]
            PrivateKey = $secret
            Address = 10.77.0.2/32
            [Peer]
            PublicKey = ${key()}
            PresharedKey = $psk
            Endpoint = 192.0.2.1:51820
            AllowedIPs = 0.0.0.0/0
        """.trimIndent().toByteArray()
        try {
            val info = JSONObject(Engine.inspect(raw))
            assertFalse(info.has("error"))
            Storage(context).apply {
                save(raw, info)
                apps = setOf("dev.vela.vpn.test")
                domains = listOf(Rule("ozon.by", true))
            }
            val stored = preferences.getString("profile", "")!!
            assertFalse(stored.contains(secret) || stored.contains(psk))
            val restored = Storage(context)
            assertArrayEquals(raw, restored.read())
            assertEquals(setOf("dev.vela.vpn.test"), restored.apps)
            assertEquals(listOf(Rule("ozon.by", true)), restored.domains)
            val bad = raw.decodeToString().replace("0.0.0.0/0", "10.0.0.0/8").toByteArray()
            assertTrue(JSONObject(Engine.inspect(bad)).getString("error").contains("Full tunnel"))
        } finally {
            raw.fill(0)
            preferences.edit().clear().commit()
        }
    }
}
