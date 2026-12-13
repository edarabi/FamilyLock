package com.edarabi.familylock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Telephony

/**
 * روی گوشی فرزند: پیامک‌های رسیده را می‌بیند و فقط اگر از شمارهٔ ثبت‌شدهٔ گوشی پدر
 * باشد و فرمتش درست باشد («FL LOCK <زمان> <امضا>» یا «FL UNLOCK <زمان> <امضا>»)، گوشی را قفل/باز می‌کند.
 * کد جفت‌سازی داخل پیامک نیست؛ فقط یک امضای کوتاه HMAC با زمان دارد.
 * پیامک قدیمی‌تر از ۳۰ دقیقه یا تکراری (زمانی که قبلاً دیده شده) نادیده گرفته می‌شود.
 */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "android.provider.Telephony.SMS_RECEIVED") return
        val prefs = Prefs(context)
        if (prefs.role != "child") return
        if (prefs.parentPhone.isEmpty()) return

        val msgs = try {
            Telephony.Sms.Intents.getMessagesFromIntent(intent)
        } catch (e: Exception) {
            null
        } ?: return
        if (msgs.isEmpty()) return

        val sender = msgs[0].originatingAddress ?: return
        if (!numberMatches(sender, prefs.parentPhone)) return

        val body = msgs.joinToString("") { it.messageBody ?: "" }.trim()
        val parts = body.split(Regex("\\s+"))
        if (parts.size != 4) return
        if (!parts[0].equals("FL", ignoreCase = true)) return
        val word = parts[1].uppercase()
        val cmd = when (word) {
            "LOCK" -> "lock"
            "UNLOCK" -> "unlock"
            else -> return
        }
        val tSec = parts[2].toLongOrNull() ?: return
        val nowSec = System.currentTimeMillis() / 1000
        if (Math.abs(nowSec - tSec) > 30 * 60) return
        if (tSec <= prefs.lastSmsT) return
        if (!Util.same(Util.smsSig(prefs.code, word, parts[2]), parts[3].lowercase())) return
        prefs.lastSmsT = tSec

        val svc = Intent(context, ChildService::class.java).putExtra("smsCmd", cmd)
        try {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(svc) else context.startService(svc)
        } catch (e: Exception) {
        }
    }

    private fun numberMatches(a: String, b: String): Boolean {
        fun norm(s: String) = s.filter { it.isDigit() }.takeLast(10)
        val na = norm(a)
        val nb = norm(b)
        return na.length == 10 && na == nb
    }
}
