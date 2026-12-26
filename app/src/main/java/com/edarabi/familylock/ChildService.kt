package com.edarabi.familylock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * سرویس گوشی فرزند: یک سرور کوچک HTTP روی شبکه محلی که فقط فرمان‌های امضاشده با کد جفت‌سازی را می‌پذیرد.
 * همیشه یک اعلان دائمی نشان می‌دهد تا فرزند بداند گوشی تحت کنترل والدین است.
 */
class ChildService : Service() {

    companion object {
        const val CH_FG = "fl_fg"
        const val CH_ALERT = "fl_alert"
        const val MSG = "به دستور پدرت گوشی قفل شده ❤️"
        const val MSG_TIMER = "⏳ مدت مجاز استفاده از گوشی به پایان رسیده"
        const val MSG_SCHEDULE = "🌙 طبق برنامه زمانی، الان وقت استفاده از گوشی نیست"
    }

    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var running = false
    private var serverSocket: ServerSocket? = null
    private var receiverOn = false
    private var tickerStarted = false
    private var lastEffectiveLocked = false
    private var nsdManager: NsdManager? = null
    private var nsdListener: NsdManager.RegistrationListener? = null
    private var nsdRegisteredCode: String? = null

    private var volObserver: android.database.ContentObserver? = null
    private var volReceiverOn = false
    private var capTickStarted = false

    private val volReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            enforceVolCap()
        }
    }

    private val capTick = object : Runnable {
        override fun run() {
            enforceVolCap()
            handler.postDelayed(this, 3_000)
        }
    }

    private val seen = LinkedHashMap<String, Long>()
    private val fails = HashMap<String, Pair<Int, Long>>()

    private val prefs by lazy { Prefs(this) }
    private val am by lazy { getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    private val dpm by lazy { getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager }
    private val admin by lazy { ComponentName(this, LockAdmin::class.java) }

    private val relock = Runnable { if (effectiveLocked()) lockNow() }

    private val scheduleTick = object : Runnable {
        override fun run() {
            checkUsageTimer()
            evaluateSchedule()
            preferWifiNetwork()
            handler.postDelayed(this, 20_000)
        }
    }

    /**
     * کل این برنامه (سرور محلی) را مجبور کن از وای‌فای استفاده کند، نه از تونل وی‌پی‌ان —
     * تا وقتی وی‌پی‌ان روی گوشی فرزند روشن است هم، گوشی پدر بتواند وصل شود.
     * (این کار فقط روی خودِ همین برنامه اثر دارد، نه روی بقیهٔ برنامه‌های گوشی.)
     */
    private fun preferWifiNetwork() {
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val wifi = cm.allNetworks.firstOrNull { n ->
                val caps = cm.getNetworkCapabilities(n)
                caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            }
            if (wifi != null) cm.bindProcessToNetwork(wifi)
        } catch (e: Exception) {
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (effectiveLocked()) onScreenOnWhileLocked()
        }
    }

    /** اگر فرزند قفل خودِ گوشی را رد کند (اثر انگشت/رمز)، پیام قفل دوباره نشان داده می‌شود و کمی بعد گوشی دوباره قفل می‌شود */
    private val presentReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (effectiveLocked()) {
                showLockMessage()
                handler.removeCallbacks(relock)
                handler.postDelayed(relock, 15_000)
            }
        }
    }
    private var presentOn = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CH_FG, "وضعیت قفل‌یار", NotificationManager.IMPORTANCE_LOW)
            )
            nm.createNotificationChannel(
                NotificationChannel(CH_ALERT, "پیام قفل", NotificationManager.IMPORTANCE_HIGH)
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.getStringExtra("smsCmd")) {
            "lock" -> {
                prefs.lockMessage = textManual()
                prefs.addLog("قفل شد (پیامک پدر)")
            }
            "unlock" -> prefs.addLog("باز شد (پیامک پدر)")
        }
        val n = builder(CH_FG)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("قفل‌یار فعال است")
            .setContentText("این گوشی از طرف والدین قابل کنترل است")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
        if (!running) startServer()
        if (!receiverOn) {
            registerReceiver(screenReceiver, IntentFilter(Intent.ACTION_SCREEN_ON))
            receiverOn = true
            if (effectiveLocked()) lockNow()
        }
        if (!presentOn) {
            try {
                registerReceiver(presentReceiver, IntentFilter(Intent.ACTION_USER_PRESENT))
                presentOn = true
            } catch (e: Exception) {
            }
        }
        if (!tickerStarted) {
            tickerStarted = true
            lastEffectiveLocked = effectiveLocked()
            handler.post(scheduleTick)
        }
        ensureNsdRegistered()
        preferWifiNetwork()
        startVolWatch()
        when (intent?.getStringExtra("smsCmd")) {
            "lock" -> {
                prefs.locked = true
                lockNow()
            }
            "unlock" -> {
                prefs.locked = false
                handler.removeCallbacks(relock)
                try {
                    getSystemService(NotificationManager::class.java).cancel(2)
                } catch (e: Exception) {
                }
            }
        }
        return START_STICKY
    }

    /** این گوشی را روی شبکه محلی اعلام کن تا گوشی پدر خودش IP را پیدا کند، بدون نیاز به وارد کردن دستی */
    private fun ensureNsdRegistered() {
        if (nsdRegisteredCode == prefs.code && nsdListener != null) return
        val mgr = (getSystemService(Context.NSD_SERVICE) as? NsdManager) ?: return
        nsdManager = mgr
        nsdListener?.let {
            try {
                mgr.unregisterService(it)
            } catch (e: Exception) {
            }
        }
        val info = NsdServiceInfo()
        info.serviceName = "FamilyLock"
        info.serviceType = "_familylock._tcp."
        info.port = PORT
        try {
            info.setAttribute("h", Discovery.attr(prefs.code))
        } catch (e: Exception) {
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(si: NsdServiceInfo) {}
            override fun onRegistrationFailed(si: NsdServiceInfo, errorCode: Int) {}
            override fun onServiceUnregistered(si: NsdServiceInfo) {}
            override fun onUnregistrationFailed(si: NsdServiceInfo, errorCode: Int) {}
        }
        try {
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
            nsdListener = listener
            nsdRegisteredCode = prefs.code
        } catch (e: Exception) {
        }
    }

    override fun onDestroy() {
        running = false
        try {
            serverSocket?.close()
        } catch (e: Exception) {
        }
        if (receiverOn) {
            try {
                unregisterReceiver(screenReceiver)
            } catch (e: Exception) {
            }
            receiverOn = false
        }
        handler.removeCallbacks(capTick)
        capTickStarted = false
        volObserver?.let {
            try {
                contentResolver.unregisterContentObserver(it)
            } catch (e: Exception) {
            }
        }
        volObserver = null
        if (volReceiverOn) {
            try {
                unregisterReceiver(volReceiver)
            } catch (e: Exception) {
            }
            volReceiverOn = false
        }
        if (presentOn) {
            try {
                unregisterReceiver(presentReceiver)
            } catch (e: Exception) {
            }
            presentOn = false
        }
        handler.removeCallbacks(relock)
        handler.removeCallbacks(scheduleTick)
        nsdListener?.let {
            try {
                nsdManager?.unregisterService(it)
            } catch (e: Exception) {
            }
        }
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun builder(channel: String): Notification.Builder =
        if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, channel) else Notification.Builder(this)

    // ---------------- سرور ----------------

    private fun startServer() {
        running = true
        Thread {
            try {
                val ss = ServerSocket()
                ss.reuseAddress = true
                ss.bind(InetSocketAddress(PORT))
                serverSocket = ss
                while (running) {
                    val s = ss.accept()
                    Thread { handle(s) }.start()
                }
            } catch (e: Exception) {
                running = false
            }
        }.start()
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (sb.length < 4096) {
            val c = input.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) break
            if (c != '\r'.code) sb.append(c.toChar())
        }
        return sb.toString()
    }

    private fun handle(s: Socket) {
        try {
            s.soTimeout = 5000
            val input = BufferedInputStream(s.getInputStream())
            readLine(input) ?: return
            var len = 0
            var time = ""
            var sig = ""
            while (true) {
                val l = readLine(input) ?: break
                if (l.isEmpty()) break
                val i = l.indexOf(':')
                if (i > 0) {
                    val k = l.substring(0, i).trim().lowercase()
                    val v = l.substring(i + 1).trim()
                    when (k) {
                        "content-length" -> len = v.toIntOrNull() ?: 0
                        "x-time" -> time = v
                        "x-sig" -> sig = v
                    }
                }
            }
            if (len < 0 || len > 1024) len = 0
            val buf = ByteArray(len)
            var read = 0
            while (read < len) {
                val n = input.read(buf, read, len - read)
                if (n < 0) break
                read += n
            }
            val body = String(buf, 0, read, Charsets.UTF_8)
            val ip = s.inetAddress?.hostAddress ?: ""
            val result = process(ip, time, sig, body)
            val bytes = result.second.toByteArray(Charsets.UTF_8)
            val reason = when (result.first) {
                200 -> "OK"
                400 -> "Bad Request"
                403 -> "Forbidden"
                409 -> "Conflict"
                429 -> "Too Many Requests"
                else -> "Error"
            }
            val head = "HTTP/1.1 ${result.first} $reason\r\n" +
                "Content-Type: application/json; charset=utf-8\r\n" +
                "Content-Length: ${bytes.size}\r\n" +
                "Connection: close\r\n\r\n"
            val out = s.getOutputStream()
            out.write(head.toByteArray(Charsets.UTF_8))
            out.write(bytes)
            out.flush()
        } catch (e: Exception) {
        } finally {
            try {
                s.close()
            } catch (e: Exception) {
            }
        }
    }

    private fun err(msg: String): String = JSONObject().put("ok", false).put("error", msg).toString()

    private fun process(ip: String, time: String, sig: String, body: String): Pair<Int, String> {
        val now = System.currentTimeMillis()
        synchronized(this) {
            val f = fails[ip]
            if (f != null && f.first >= 5 && now - f.second < 60_000) {
                return Pair(429, err("too many attempts"))
            }
        }
        val t = time.toLongOrNull()
        val expected = Util.hmac(prefs.code, "$time|$body")
        if (t == null || abs(now - t) > 5 * 60_000 || !Util.same(expected, sig)) {
            synchronized(this) {
                val f = fails[ip]
                val cur = if (f == null || now - f.second > 60_000) 1 else f.first + 1
                fails[ip] = Pair(cur, now)
            }
            return Pair(403, err("denied"))
        }
        synchronized(this) {
            val it = seen.entries.iterator()
            while (it.hasNext()) {
                if (now - it.next().value > 6 * 60_000) it.remove()
            }
            if (seen.containsKey(sig)) return Pair(409, err("replay"))
            seen[sig] = now
            fails.remove(ip)
        }
        if (!prefs.paired) prefs.paired = true

        val params = HashMap<String, String>()
        for (part in body.split("&")) {
            val kv = part.split("=", limit = 2)
            if (kv.size == 2) params[kv[0]] = kv[1]
        }
        when (params["a"] ?: "") {
            "status" -> {
            }
            "volup" -> {
                adjust(AudioManager.ADJUST_RAISE)
                followCap()
            }
            "voldown" -> {
                adjust(AudioManager.ADJUST_LOWER)
                followCap()
            }
            "mute" -> mute(true)
            "unmute" -> {
                mute(false)
                enforceVolCap()
            }
            "vol" -> {
                setVolumePercent(params["v"]?.toIntOrNull() ?: 0)
                followCap()
            }
            "volcap" -> {
                if (params["on"] == "1") {
                    prefs.volCap = currentVolPercent()
                    prefs.addLog("سقف صدا فعال شد (${prefs.volCap}٪)")
                } else {
                    prefs.volCap = -1
                    prefs.addLog("سقف صدا برداشته شد")
                }
            }
            "lock" -> doLock()
            "unlock" -> doUnlock()
            "timer" -> {
                val m = params["m"]?.toIntOrNull() ?: 0
                if (m <= 0) {
                    prefs.timerActive = false
                    prefs.addLog("تایمر استفاده لغو شد")
                } else {
                    prefs.timerActive = true
                    prefs.timerEndAt = System.currentTimeMillis() + m * 60_000L
                    prefs.addLog("تایمر استفاده: $m دقیقه تنظیم شد")
                }
            }
            "setemg" -> {
                // کد اضطراری رمز‌شده می‌رسد (با کد جفت‌سازی و زمان همین درخواست)
                val v = Util.maskDigits(params["c"] ?: "", prefs.code, time, false)
                if (v.length < 4) return Pair(400, err("bad code"))
                prefs.emergencyCode = v
                prefs.addLog("کد اضطراری توسط پدر تغییر کرد")
            }
            "setmsg" -> {
                val text = try {
                    java.net.URLDecoder.decode(params["t"] ?: "", "UTF-8").trim().take(60)
                } catch (e: Exception) {
                    return Pair(400, err("bad text"))
                }
                when (params["k"]) {
                    "manual" -> prefs.msgManual = text
                    "timer" -> prefs.msgTimer = text
                    "sched" -> prefs.msgSched = text
                    else -> return Pair(400, err("bad kind"))
                }
                prefs.addLog("متن صفحهٔ قفل توسط پدر تغییر کرد")
            }
            "schedule" -> {
                val s = params["s"]?.toIntOrNull() ?: -1
                val e = params["e"]?.toIntOrNull() ?: -1
                val d = params["d"]?.toIntOrNull() ?: 127
                if (s in 0..1439 && e in 0..1439) {
                    prefs.schedStart = s
                    prefs.schedEnd = e
                    prefs.schedDays = if (d in 1..127) d else 127
                } else {
                    prefs.schedStart = -1
                    prefs.schedEnd = -1
                }
                prefs.addLog(
                    if (prefs.schedStart >= 0) "زمان‌بندی تنظیم شد (${Util.hhmm(prefs.schedStart)} تا ${Util.hhmm(prefs.schedEnd)})"
                    else "زمان‌بندی غیرفعال شد"
                )
                evaluateSchedule()
            }
            else -> return Pair(400, err("bad action"))
        }
        return Pair(200, statusJson())
    }

    // ---------------- صدا ----------------

    private fun adjust(dir: Int) {
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, 0)
        try {
            am.adjustStreamVolume(AudioManager.STREAM_RING, dir, 0)
        } catch (e: Exception) {
        }
    }

    private fun mute(on: Boolean) {
        val d = if (on) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, d, 0)
        try {
            am.adjustStreamVolume(AudioManager.STREAM_RING, d, 0)
        } catch (e: Exception) {
        }
    }

    private fun setVolumePercent(p: Int) {
        val pct = p.coerceIn(0, 100)
        mute(false)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, (pct * max / 100.0).roundToInt(), 0)
        try {
            val maxR = am.getStreamMaxVolume(AudioManager.STREAM_RING)
            am.setStreamVolume(AudioManager.STREAM_RING, (pct * maxR / 100.0).roundToInt(), 0)
        } catch (e: Exception) {
        }
    }

    // ---------------- سقف صدا ----------------

    private fun currentVolPercent(): Int {
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max
    }

    /** وقتی سقف فعال است، هر تغییر صدا از طرف پدر، سقف جدید می‌شود */
    private fun followCap() {
        if (prefs.volCap >= 0) prefs.volCap = currentVolPercent()
    }

    private fun capStream(stream: Int, cap: Int) {
        try {
            val max = am.getStreamMaxVolume(stream)
            val limit = Math.ceil(cap * max / 100.0 - 1e-6).toInt().coerceIn(0, max)
            if (am.getStreamVolume(stream) > limit) am.setStreamVolume(stream, limit, 0)
        } catch (e: Exception) {
        }
    }

    /** اگر فرزند صدا را بالاتر از سقف ببرد، فوراً به سقف برمی‌گردد */
    private fun enforceVolCap() {
        val cap = prefs.volCap
        if (cap < 0) return
        capStream(AudioManager.STREAM_MUSIC, cap)
        capStream(AudioManager.STREAM_RING, cap)
    }

    private fun startVolWatch() {
        if (volObserver == null) {
            val o = object : android.database.ContentObserver(handler) {
                override fun onChange(selfChange: Boolean) {
                    enforceVolCap()
                }
            }
            try {
                contentResolver.registerContentObserver(android.provider.Settings.System.CONTENT_URI, true, o)
                volObserver = o
            } catch (e: Exception) {
            }
        }
        if (!volReceiverOn) {
            try {
                val f = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
                if (Build.VERSION.SDK_INT >= 33) registerReceiver(volReceiver, f, Context.RECEIVER_EXPORTED)
                else registerReceiver(volReceiver, f)
                volReceiverOn = true
            } catch (e: Exception) {
            }
        }
        if (!capTickStarted) {
            capTickStarted = true
            handler.post(capTick)
        }
    }

    // ---------------- قفل ----------------

    private fun lockNow() {
        try {
            if (dpm.isAdminActive(admin)) dpm.lockNow()
        } catch (e: Exception) {
        }
    }

    private fun textManual() = prefs.msgManual.ifEmpty { MSG }
    private fun textTimer() = prefs.msgTimer.ifEmpty { MSG_TIMER }
    private fun textSched() = prefs.msgSched.ifEmpty { MSG_SCHEDULE }

    private fun doLock() {
        prefs.lockMessage = textManual()
        prefs.locked = true
        prefs.addLog("قفل شد (دستور پدر)")
        lockNow()
    }

    private fun checkUsageTimer() {
        if (prefs.timerActive && System.currentTimeMillis() >= prefs.timerEndAt) {
            prefs.timerActive = false
            prefs.lockMessage = textTimer()
            prefs.locked = true
            prefs.addLog("قفل خودکار (پایان زمان مجاز استفاده)")
            lockNow()
            lastEffectiveLocked = true
        }
    }

    private fun doUnlock() {
        prefs.locked = false
        prefs.addLog("باز شد (دستور پدر)")
        handler.removeCallbacks(relock)
        try {
            getSystemService(NotificationManager::class.java).cancel(2)
        } catch (e: Exception) {
        }
    }

    /** وقتی فرزند صفحه را روشن می‌کند: پیام را نشان بده و چند ثانیه بعد دوباره قفل کن */
    private fun onScreenOnWhileLocked() {
        showLockMessage()
        handler.removeCallbacks(relock)
        // ۳۰ ثانیه فرصت تا پیام دیده شود و در صورت نیاز کد اضطراری زده شود
        handler.postDelayed(relock, 30_000)
    }

    private fun showLockMessage() {
        val msg = prefs.lockMessage.ifEmpty { MSG }
        val i = Intent(this, LockMessageActivity::class.java)
            .putExtra("msg", msg)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        try {
            val pi = PendingIntent.getActivity(
                this, 1, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val n = builder(CH_ALERT)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(msg)
                .setContentText("برای کد اضطراری، همین‌جا را لمس کن")
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_ALARM)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setFullScreenIntent(pi, true)
                .build()
            getSystemService(NotificationManager::class.java).notify(2, n)
        } catch (e: Exception) {
        }
        try {
            startActivity(i)
        } catch (e: Exception) {
        }
    }

    // ---------------- زمان‌بندی خودکار ----------------

    private fun inSchedule(): Boolean {
        val s = prefs.schedStart
        val e = prefs.schedEnd
        if (s < 0 || e < 0 || s == e) return false
        val cal = Calendar.getInstance()
        val now = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val today = cal.get(Calendar.DAY_OF_WEEK) - 1 // یکشنبه = ۰ ... شنبه = ۶
        val yesterday = (today + 6) % 7
        val mask = prefs.schedDays
        fun on(d: Int) = ((mask shr d) and 1) == 1
        return if (s < e) {
            on(today) && now in s until e
        } else {
            // بازه‌ی شبانه: بخش شب به روز شروع و بخش صبح به روز قبل تعلق دارد
            (now >= s && on(today)) || (now < e && on(yesterday))
        }
    }

    private fun effectiveLocked(): Boolean = prefs.locked || inSchedule()

    private fun evaluateSchedule() {
        val eff = effectiveLocked()
        if (eff && !lastEffectiveLocked) {
            if (!prefs.locked) {
                prefs.lockMessage = textSched()
                prefs.addLog("قفل خودکار (زمان‌بندی)")
            }
            lockNow()
        }
        lastEffectiveLocked = eff
    }

    // ---------------- وضعیت ----------------

    private fun statusJson(): String {
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val bi = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = bi?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = bi?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val st = bi?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        return JSONObject()
            .put("ok", true)
            .put("vol", cur * 100 / max)
            .put("muted", am.isStreamMute(AudioManager.STREAM_MUSIC))
            .put("locked", prefs.locked)
            .put("battery", if (level >= 0 && scale > 0) level * 100 / scale else -1)
            .put("charging", charging)
            .put("screen", pm.isInteractive)
            .put("admin", dpm.isAdminActive(admin))
            .put("schedStart", prefs.schedStart)
            .put("schedEnd", prefs.schedEnd)
            .put("schedDays", prefs.schedDays)
            .put("volCap", prefs.volCap)
            .put("msgManual", prefs.msgManual)
            .put("msgTimer", prefs.msgTimer)
            .put("msgSched", prefs.msgSched)
            .put("log", JSONArray(prefs.logList()))
            .put(
                "timerLeft",
                if (prefs.timerActive) ((prefs.timerEndAt - System.currentTimeMillis()) / 60_000L).toInt().coerceAtLeast(0) else -1
            )
            .toString()
    }
}
