package com.edarabi.familylock

import android.content.Context
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Collections
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

const val PORT = 8765

object Util {
    fun hmac(key: String, data: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal(data.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    fun same(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    fun newCode(): String {
        val r = SecureRandom()
        val sb = StringBuilder()
        repeat(8) { sb.append(r.nextInt(10)) }
        return sb.toString()
    }

    /** تبدیل ارقام فارسی و عربی به انگلیسی */
    fun fixDigits(s: String): String {
        val sb = StringBuilder()
        for (c in s) {
            when (c) {
                in '۰'..'۹' -> sb.append('0' + (c - '۰'))
                in '٠'..'٩' -> sb.append('0' + (c - '٠'))
                '٫', '،' -> sb.append('.')
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    /** آدرس IPv4 این گوشی در شبکه محلی (وای‌فای یا هات‌اسپات) */
    fun localIp(): String {
        var fallback = ""
        try {
            val all = NetworkInterface.getNetworkInterfaces() ?: return ""
            for (ni in Collections.list(all)) {
                if (!ni.isUp || ni.isLoopback) continue
                for (a in Collections.list(ni.inetAddresses)) {
                    if (a is Inet4Address && !a.isLoopbackAddress) {
                        val ip = a.hostAddress ?: continue
                        val n = ni.name.lowercase()
                        if (n.startsWith("wlan") || n.startsWith("ap") || n.startsWith("swlan")) return ip
                        if (fallback.isEmpty()) fallback = ip
                    }
                }
            }
        } catch (e: Exception) {
        }
        return fallback
    }
}

class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("fl", Context.MODE_PRIVATE)

    var role: String
        get() = sp.getString("role", "") ?: ""
        set(v) {
            sp.edit().putString("role", v).apply()
        }

    /** کد جفت‌سازی گوشی فرزند */
    var code: String
        get() {
            var c = sp.getString("code", "") ?: ""
            if (c.isEmpty()) {
                c = Util.newCode()
                sp.edit().putString("code", c).apply()
            }
            return c
        }
        set(v) {
            sp.edit().putString("code", v).putBoolean("paired", false).apply()
        }

    /** آیا گوشی پدر قبلاً با موفقیت وصل شده؟ (بعد از آن کد روی گوشی فرزند پنهان می‌شود) */
    var paired: Boolean
        get() = sp.getBoolean("paired", false)
        set(v) {
            sp.edit().putBoolean("paired", v).apply()
        }

    var locked: Boolean
        get() = sp.getBoolean("locked", false)
        set(v) {
            sp.edit().putBoolean("locked", v).apply()
        }

    /** در گوشی پدر: آدرس و کد گوشی فرزند */
    var childIp: String
        get() = sp.getString("childIp", "") ?: ""
        set(v) {
            sp.edit().putString("childIp", v).apply()
        }

    var childCode: String
        get() = sp.getString("childCode", "") ?: ""
        set(v) {
            sp.edit().putString("childCode", v).apply()
        }
}
