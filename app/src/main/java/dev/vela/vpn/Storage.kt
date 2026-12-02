package dev.vela.vpn

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.IDN
import java.security.KeyStore
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object Engine {
    init { System.loadLibrary("vela") }
    external fun inspect(profile: ByteArray): String
    external fun start(fd: Int, profile: ByteArray, ip: String, domains: String): Int
    external fun stop()
}

data class Rule(val name: String, val subdomains: Boolean) {
    companion object {
        fun normalize(text: String): String? {
            val ascii = runCatching { IDN.toASCII(text.trim().removeSuffix("."), IDN.USE_STD3_ASCII_RULES) }.getOrNull()
                ?.lowercase(Locale.ROOT) ?: return null
            return ascii.takeIf { it.length <= 253 && '.' in it && it.any { c -> c in 'a'..'z' } &&
                it.split('.').all { label -> label.length in 1..63 && label.first() != '-' && label.last() != '-' } }
        }
    }
}

class Storage(context: Context) {
    private val prefs = context.getSharedPreferences("vela", Context.MODE_PRIVATE)
    val hasProfile get() = prefs.contains("profile")
    val ipv6 get() = prefs.getBoolean("v6", false)
    var apps: Set<String>
        get() = prefs.getStringSet("apps", emptySet()).orEmpty().toSet()
        set(value) { prefs.edit().putStringSet("apps", value.toSet()).apply() }
    val domainJson get() = prefs.getString("domains", "[]")!!
    var domains: List<Rule>
        get() = JSONArray(domainJson).let { a -> List(a.length()) { a.getJSONObject(it).run { Rule(getString("name"), getBoolean("subdomains")) } } }
        set(value) {
            val a = JSONArray()
            value.sortedBy { it.name }.forEach { a.put(JSONObject().put("name", it.name).put("subdomains", it.subdomains)) }
            prefs.edit().putString("domains", a.toString()).apply()
        }

    private fun key(create: Boolean): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey("vela.profile.1", null) as? SecretKey)?.let { return it }
        check(create)
        val spec = KeyGenParameterSpec.Builder("vela.profile.1", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }.generateKey()
    }

    fun save(raw: ByteArray, info: JSONObject) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key(true)) }
        val payload = cipher.iv + cipher.doFinal(raw)
        check(prefs.edit().putString("profile", Base64.encodeToString(payload, Base64.NO_WRAP))
            .putBoolean("v6", info.getBoolean("ipv6")).commit())
    }

    fun read(): ByteArray {
        val payload = Base64.decode(prefs.getString("profile", null), Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, payload, 0, 12))
        return cipher.doFinal(payload, 12, payload.size - 12)
    }
}
