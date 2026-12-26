package com.edarabi.familylock

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class Status(
    val ok: Boolean,
    val error: String = "",
    val vol: Int = 0,
    val muted: Boolean = false,
    val locked: Boolean = false,
    val battery: Int = -1,
    val charging: Boolean = false,
    val screen: Boolean = false,
    val admin: Boolean = true,
    val schedStart: Int = -1,
    val schedEnd: Int = -1,
    val schedDays: Int = 127,
    val volCap: Int = -1,
    val msgManual: String = "",
    val msgTimer: String = "",
    val msgSched: String = "",
    val log: List<String> = emptyList(),
    val timerLeft: Int = -1
)

/** سمت گوشی پدر: ارسال فرمان امضاشده به گوشی فرزند */
object Client {
    /** شبکهٔ وای‌فای را مستقیم پیدا کن تا حتی اگر وی‌پی‌ان فعال و پیش‌فرض باشد، ارتباط محلی قطع نشود */
    private fun wifiNetwork(context: Context): android.net.Network? {
        return try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return null
            cm.allNetworks.firstOrNull { n ->
                val caps = cm.getNetworkCapabilities(n)
                caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            }
        } catch (e: Exception) {
            null
        }
    }

    /** پیشوند فرمان تغییر کد اضطراری؛ مقدار کد قبل از ارسال رمز می‌شود */
    const val EMG_PREFIX = "a=setemg&c="

    fun call(context: Context, ip: String, code: String, rawBody: String): Status {
        try {
            val t = System.currentTimeMillis().toString()
            var body = rawBody
            if (body.startsWith(EMG_PREFIX)) {
                val enc = Util.maskDigits(body.removePrefix(EMG_PREFIX), code, t, true)
                if (enc.isEmpty()) return Status(false, "کد اضطراری باید فقط رقم باشد")
                body = EMG_PREFIX + enc
            }
            val sig = Util.hmac(code, "$t|$body")
            val url = URL("http://$ip:$PORT/api")
            val net = wifiNetwork(context)
            val c = (if (net != null) net.openConnection(url) else url.openConnection()) as HttpURLConnection
            c.connectTimeout = 3000
            c.readTimeout = 4000
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("X-Time", t)
            c.setRequestProperty("X-Sig", sig)
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val resp = c.responseCode
            val stream = if (resp in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            c.disconnect()
            if (resp == 200) {
                val j = JSONObject(text)
                val logArr = ArrayList<String>()
                val arr = j.optJSONArray("log")
                if (arr != null) for (i in 0 until arr.length()) logArr.add(arr.getString(i))
                return Status(
                    ok = true,
                    vol = j.optInt("vol"),
                    muted = j.optBoolean("muted"),
                    locked = j.optBoolean("locked"),
                    battery = j.optInt("battery", -1),
                    charging = j.optBoolean("charging"),
                    screen = j.optBoolean("screen"),
                    admin = j.optBoolean("admin", true),
                    schedStart = j.optInt("schedStart", -1),
                    schedEnd = j.optInt("schedEnd", -1),
                    schedDays = j.optInt("schedDays", 127),
                    volCap = j.optInt("volCap", -1),
                    msgManual = j.optString("msgManual", ""),
                    msgTimer = j.optString("msgTimer", ""),
                    msgSched = j.optString("msgSched", ""),
                    log = logArr,
                    timerLeft = j.optInt("timerLeft", -1)
                )
            }
            val msg = when (resp) {
                403 -> "کد اشتباه است (یا ساعت دو گوشی خیلی اختلاف دارد)"
                429 -> "تلاش اشتباه زیاد بود؛ یک دقیقه صبر کن"
                409 -> "درخواست تکراری"
                else -> "خطا ($resp)"
            }
            return Status(false, msg)
        } catch (e: Exception) {
            return Status(false, "اتصال به گوشی فرزند برقرار نشد (وای‌فای و آدرس را بررسی کن)")
        }
    }
}
