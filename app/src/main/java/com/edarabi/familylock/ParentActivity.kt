package com.edarabi.familylock

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class ParentActivity : Activity() {

    private lateinit var prefs: Prefs
    private val h = Handler(Looper.getMainLooper())
    private var statusView: TextView? = null
    private var seek: SeekBar? = null
    private var dragging = false
    private var polling = false

    private val poll = object : Runnable {
        override fun run() {
            if (!polling) return
            send("a=status")
            h.postDelayed(this, 3000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        render()
    }

    override fun onResume() {
        super.onResume()
        polling = true
        h.removeCallbacks(poll)
        h.post(poll)
    }

    override fun onPause() {
        super.onPause()
        polling = false
        h.removeCallbacks(poll)
    }

    private fun paired() = prefs.childIp.isNotEmpty() && prefs.childCode.isNotEmpty()

    private fun send(body: String) {
        if (!paired()) return
        val ip = prefs.childIp
        val code = prefs.childCode
        Thread {
            val r = Client.call(ip, code, body)
            runOnUiThread { showStatus(r) }
        }.start()
    }

    private fun showStatus(r: Status) {
        val sv = statusView ?: return
        if (!r.ok) {
            sv.text = "❌ " + r.error
            return
        }
        val sb = StringBuilder()
        sb.append("✅ متصل\n")
        sb.append("صدا: ").append(r.vol).append("٪")
        if (r.muted) sb.append(" (بی‌صدا)")
        sb.append("\nقفل: ").append(if (r.locked) "فعال 🔒" else "باز 🔓")
        sb.append("\nصفحه: ").append(if (r.screen) "روشن" else "خاموش")
        if (r.battery >= 0) {
            sb.append("\nباتری: ").append(r.battery).append("٪")
            if (r.charging) sb.append(" (در حال شارژ)")
        }
        if (!r.admin) {
            sb.append("\n⚠️ مجوز «مدیر دستگاه» روی گوشی فرزند فعال نیست؛ قفل کار نمی‌کند.")
        }
        sv.text = sb.toString()
        val s = seek
        if (s != null && !dragging) s.progress = r.vol
    }

    private fun render() {
        if (paired()) renderPanel() else renderForm()
    }

    private fun changeRole() {
        prefs.role = ""
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private fun renderForm() {
        statusView = null
        seek = null
        val ipEdit = EditText(this)
        ipEdit.hint = "آدرس گوشی فرزند، مثل 192.168.1.20"
        ipEdit.setText(prefs.childIp)
        ipEdit.inputType = InputType.TYPE_CLASS_TEXT
        ipEdit.layoutDirection = View.LAYOUT_DIRECTION_LTR
        ipEdit.textDirection = View.TEXT_DIRECTION_LTR
        val codeEdit = EditText(this)
        codeEdit.hint = "کد جفت‌سازی ۸ رقمی"
        codeEdit.inputType = InputType.TYPE_CLASS_NUMBER
        codeEdit.layoutDirection = View.LAYOUT_DIRECTION_LTR
        codeEdit.textDirection = View.TEXT_DIRECTION_LTR

        setContentView(screen {
            addView(uiText("اتصال به گوشی فرزند", 24f, true))
            addView(uiText("روی گوشی فرزند برنامه را در حالت «فرزند» باز کن؛ آدرس و کد همان‌جا نوشته شده. هر دو گوشی باید به یک وای‌فای وصل باشند.", 15f))
            addView(ipEdit)
            addView(codeEdit)
            addView(uiButton("ذخیره و اتصال") {
                val ip = Util.fixDigits(ipEdit.text.toString()).trim()
                val code = Util.fixDigits(codeEdit.text.toString()).trim()
                if (!Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(ip) || code.length != 8) {
                    Toast.makeText(this@ParentActivity, "آدرس یا کد درست نیست", Toast.LENGTH_SHORT).show()
                } else {
                    prefs.childIp = ip
                    prefs.childCode = code
                    render()
                    send("a=status")
                }
            })
            addView(uiButton("تغییر نقش این گوشی") { changeRole() })
        })
    }

    private fun renderPanel() {
        val sv = uiText("در حال اتصال…", 17f)
        statusView = sv

        val sb = SeekBar(this)
        sb.max = 100
        sb.layoutDirection = View.LAYOUT_DIRECTION_LTR
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                dragging = true
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                dragging = false
                send("a=vol&v=" + (seekBar?.progress ?: 0))
            }
        })
        seek = sb

        setContentView(screen {
            addView(uiText("کنترل گوشی فرزند", 24f, true))
            addView(sv)
            addView(uiText("صدا", 18f, true))
            addView(sb)
            addView(uiRow(
                uiButton("➖ کمتر") { send("a=voldown") },
                uiButton("➕ بیشتر") { send("a=volup") }
            ))
            addView(uiRow(
                uiButton("🔇 بی‌صدا") { send("a=mute") },
                uiButton("🔊 باصدا") { send("a=unmute") }
            ))
            addView(uiText("قفل صفحه", 18f, true))
            addView(uiRow(
                uiButton("🔒 قفل کن") { send("a=lock") },
                uiButton("🔓 باز کن") { send("a=unlock") }
            ))
            addView(uiButton("تغییر مشخصات گوشی فرزند") {
                prefs.childIp = ""
                prefs.childCode = ""
                render()
            })
            addView(uiButton("تغییر نقش این گوشی") { changeRole() })
        })
        send("a=status")
    }
}
