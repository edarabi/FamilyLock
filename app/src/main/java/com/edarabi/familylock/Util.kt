package com.edarabi.familylock

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

const val PORT = 8765

data class ChildEntry(val name: String, val ip: String, val code: String, val phone: String = "")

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
    private val pinSalt = "familylock-pin-salt-v1"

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

    /** (قدیمی، فقط برای مهاجرت به فهرست چندتایی) */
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

    // ---------------- فهرست چند گوشی فرزند (در گوشی پدر) ----------------

    private fun childrenArr(): JSONArray =
        try {
            JSONArray(sp.getString("children", "[]") ?: "[]")
        } catch (e: Exception) {
            JSONArray()
        }

    private fun saveChildrenArr(arr: JSONArray) {
        sp.edit().putString("children", arr.toString()).apply()
    }

    fun children(): List<ChildEntry> {
        val arr = childrenArr()
        val list = ArrayList<ChildEntry>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            list.add(ChildEntry(o.optString("name"), o.optString("ip"), o.optString("code"), o.optString("phone")))
        }
        return list
    }

    fun addChild(name: String, ip: String, code: String, phone: String = "") {
        val arr = childrenArr()
        arr.put(JSONObject().put("name", name).put("ip", ip).put("code", code).put("phone", phone))
        saveChildrenArr(arr)
        selectedChild = arr.length() - 1
    }

    fun updateChild(i: Int, name: String, ip: String, code: String, phone: String = "") {
        val arr = childrenArr()
        if (i < 0 || i >= arr.length()) return
        arr.put(i, JSONObject().put("name", name).put("ip", ip).put("code", code).put("phone", phone))
        saveChildrenArr(arr)
    }

    fun removeChild(i: Int) {
        val arr = childrenArr()
        val out = JSONArray()
        for (j in 0 until arr.length()) if (j != i) out.put(arr.get(j))
        saveChildrenArr(out)
        if (selectedChild >= out.length()) selectedChild = out.length() - 1
    }

    var selectedChild: Int
        get() = sp.getInt("selectedChild", 0)
        set(v) {
            sp.edit().putInt("selectedChild", v).apply()
        }

    /** اگر قبلاً فقط یک گوشی فرزند (روش قدیمی) ثبت شده، آن را به فهرست جدید منتقل کن */
    fun migrateLegacyChild() {
        if (children().isEmpty() && childIp.isNotEmpty() && childCode.isNotEmpty()) {
            addChild("فرزند ۱", childIp, childCode)
        }
    }

    // ---------------- رمز ورود به برنامه ----------------

    var pinHash: String
        get() = sp.getString("pinHash", "") ?: ""
        set(v) {
            sp.edit().putString("pinHash", v).apply()
        }

    val pinSet: Boolean get() = pinHash.isNotEmpty()

    fun setPin(raw: String) {
        pinHash = Util.hmac(pinSalt, raw)
    }

    fun checkPin(raw: String): Boolean =
        pinHash.isNotEmpty() && Util.same(pinHash, Util.hmac(pinSalt, raw))

    // ---------------- کد اضطراری باز کردن قفل (روی خود گوشی فرزند) ----------------

    var emergencyCode: String
        get() {
            var c = sp.getString("emergencyCode", "") ?: ""
            if (c.isEmpty()) {
                // پیش‌فرض ساده؛ پدر می‌تواند از گوشی خودش آن را عوض کند
                c = "000000"
                sp.edit().putString("emergencyCode", c).apply()
            }
            return c
        }
        set(v) {
            sp.edit().putString("emergencyCode", v).apply()
        }

    // ---------------- پیامی که روی صفحه قفل نشان داده می‌شود (علت آخرین قفل) ----------------

    var lockMessage: String
        get() = sp.getString("lockMessage", "") ?: ""
        set(v) {
            sp.edit().putString("lockMessage", v).apply()
        }

    // ---------------- تایمر محدودیت زمانی استفاده ----------------

    var timerActive: Boolean
        get() = sp.getBoolean("timerActive", false)
        set(v) {
            sp.edit().putBoolean("timerActive", v).apply()
        }

    var timerEndAt: Long
        get() = sp.getLong("timerEndAt", 0L)
        set(v) {
            sp.edit().putLong("timerEndAt", v).apply()
        }

    // ---------------- زمان‌بندی قفل خودکار (روی گوشی فرزند) ----------------

    var schedStart: Int
        get() = sp.getInt("schedStart", -1)
        set(v) {
            sp.edit().putInt("schedStart", v).apply()
        }

    var schedEnd: Int
        get() = sp.getInt("schedEnd", -1)
        set(v) {
            sp.edit().putInt("schedEnd", v).apply()
        }

    // ---------------- شمارهٔ گوشی پدر (برای فرمان‌های پیامکی، روی گوشی فرزند) ----------------

    var parentPhone: String
        get() = sp.getString("parentPhone", "") ?: ""
        set(v) {
            sp.edit().putString("parentPhone", v).apply()
        }

    // ---------------- فعالیت‌های اخیر ----------------

    fun addLog(text: String) {
        val ts = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        val cur = logList().toMutableList()
        cur.add(0, "$ts $text")
        while (cur.size > 8) cur.removeAt(cur.size - 1)
        sp.edit().putString("log", cur.joinToString("\n")).apply()
    }

    fun logList(): List<String> {
        val s = sp.getString("log", "") ?: ""
        return if (s.isEmpty()) emptyList() else s.split("\n")
    }
}
