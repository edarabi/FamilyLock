package com.edarabi.familylock

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper

/**
 * پیدا کردن خودکار گوشی فرزند روی شبکه محلی (بدون نیاز به وارد کردن دستی IP).
 * گوشی فرزند خودش را با یک اثرانگشت از کد جفت‌سازی (نه خود کد) روی شبکه اعلام می‌کند؛
 * گوشی پدر دنبال همان اثرانگشت می‌گردد و فقط در صورت تطابق، آدرس را قبول می‌کند.
 */
object Discovery {
    private const val TYPE = "_familylock._tcp."

    fun attr(code: String): String = Util.hmac("nsd-disc-v1", code)

    fun find(context: Context, code: String, timeoutMs: Long, onFound: (String) -> Unit, onDone: () -> Unit) {
        val appCtx = context.applicationContext
        val nsdManager = appCtx.getSystemService(Context.NSD_SERVICE) as? NsdManager
        if (nsdManager == null) {
            onDone()
            return
        }
        val expected = attr(code)
        val handler = Handler(Looper.getMainLooper())
        var finished = false
        var resolving = false
        val queue = ArrayDeque<NsdServiceInfo>()

        var wifiLock: WifiManager.MulticastLock? = null
        try {
            val wm = appCtx.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            wifiLock = wm?.createMulticastLock("familylock-disc")
            wifiLock?.setReferenceCounted(true)
            wifiLock?.acquire()
        } catch (e: Exception) {
        }

        lateinit var discoveryListener: NsdManager.DiscoveryListener
        lateinit var resolveListener: NsdManager.ResolveListener

        fun cleanup() {
            try {
                nsdManager.stopServiceDiscovery(discoveryListener)
            } catch (e: Exception) {
            }
            try {
                wifiLock?.release()
            } catch (e: Exception) {
            }
        }

        fun finishOnce(result: String?) {
            if (finished) return
            finished = true
            cleanup()
            handler.post {
                if (result != null) onFound(result)
                onDone()
            }
        }

        fun tryNext() {
            if (finished || resolving) return
            val next = queue.removeFirstOrNull() ?: return
            resolving = true
            try {
                nsdManager.resolveService(next, resolveListener)
            } catch (e: Exception) {
                resolving = false
                tryNext()
            }
        }

        resolveListener = object : NsdManager.ResolveListener {
            override fun onResolveFailed(si: NsdServiceInfo, errorCode: Int) {
                resolving = false
                tryNext()
            }

            override fun onServiceResolved(si: NsdServiceInfo) {
                resolving = false
                try {
                    val bytes = si.attributes?.get("h")
                    val h = if (bytes != null) String(bytes, Charsets.UTF_8) else ""
                    val host = si.host?.hostAddress
                    if (host != null && h.isNotEmpty() && Util.same(h, expected)) {
                        finishOnce(host)
                        return
                    }
                } catch (e: Exception) {
                }
                tryNext()
            }
        }

        discoveryListener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onServiceFound(si: NsdServiceInfo) {
                queue.add(si)
                tryNext()
            }

            override fun onServiceLost(si: NsdServiceInfo) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                finishOnce(null)
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }

        try {
            nsdManager.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
        } catch (e: Exception) {
            finishOnce(null)
            return
        }
        handler.postDelayed({ finishOnce(null) }, timeoutMs)
    }
}
