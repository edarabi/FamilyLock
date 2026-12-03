package com.edarabi.familylock

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class ParentActivity : Activity() {

    private lateinit var prefs: Prefs
    private val h = Handler(Looper.getMainLooper())
    private var connView: TextView? = null
    private var warnView: TextView? = null
    private var battWarnView: TextView? = null
    private var volV: TextView? = null
    private var lockV: TextView? = null
    private var screenV: TextView? = null
    private var battV: TextView? = null
    private var schedView: TextView? = null
    private var logView: TextView? = null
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
        val cv = connView ?: return
        if (!r.ok) {
            cv.text = "❌ " + r.error
            cv.background = uiBg(Pal.RED_SOFT, 20)
            cv.setTextColor(Pal.RED)
            return
        }
        cv.text = "✅ متصل به گوشی فرزند"
        cv.background = uiBg(Pal.GREEN_SOFT, 20)
        cv.setTextColor(Pal.GREEN)

        volV?.text = "${r.vol}٪${if (r.muted) " 🔇" else ""}"
        lockV?.text = if (r.locked) "قفل 🔒" else "باز 🔓"
        lockV?.setTextColor(if (r.locked) Pal.RED else Pal.GREEN)
        screenV?.text = if (r.screen) "روشن" else "خاموش"
        battV?.text = if (r.battery >= 0) "${r.battery}٪${if (r.charging) " ⚡" else ""}" else "—"
        warnView?.visibility = if (r.admin) View.GONE else View.VISIBLE
        battWarnView?.visibility = if (r.battery in 0..14 && !r.charging) View.VISIBLE else View.GONE

        schedView?.text = if (r.schedStart >= 0 && r.schedEnd >= 0)
            "فعال: هر شب ساعت ${r.schedStart} تا ${r.schedEnd} قفل می‌شود"
        else "غیرفعال"
        logView?.text = if (r.log.isEmpty()) "فعالیتی ثبت نشده" else r.log.joinToString("\n")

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
        connView = null
        warnView = null
        battWarnView = null
        volV = null
        lockV = null
        screenV = null
        battV = null
        schedView = null
        logView = null
        seek = null

        val ipEdit = uiInput("آدرس گوشی فرزند، مثل 192.168.1.20")
        ipEdit.setText(prefs.childIp)
        val codeEdit = uiInput("کد جفت‌سازی ۸ رقمی")
        codeEdit.inputType = InputType.TYPE_CLASS_NUMBER

        setContentView(screen("اتصال به گوشی فرزند", "فقط یک بار لازم است") {
            addView(uiCard {
                addView(uiText("۱. روی گوشی فرزند برنامه را در حالت «فرزند» باز کن.", 15f, top = 0))
                addView(uiText("۲. آدرس و کد ۸ رقمی همان‌جا نوشته شده؛ اینجا وارد کن.", 15f))
                addView(uiText("۳. هر دو گوشی باید به یک وای‌فای وصل باشند.", 15f))
            })
            addView(uiCard {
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
            })
            addView(uiButton("درباره سازنده", ST_SOFT) {
                startActivity(Intent(this@ParentActivity, AboutActivity::class.java))
            })
            addView(uiButton("تغییر نقش این گوشی", ST_SOFT) { changeRole() })
        })
    }

    private fun renderPanel() {
        val chip = uiChip("در حال اتصال…", Pal.AMBER_SOFT, Pal.AMBER)
        connView = chip
        val warn = uiChip("⚠️ مجوز «مدیر دستگاه» روی گوشی فرزند فعال نیست؛ قفل کار نمی‌کند.", Pal.AMBER_SOFT, Pal.AMBER)
        warn.visibility = View.GONE
        warnView = warn
        val battWarn = uiChip("🔋 باتری گوشی فرزند کم است", Pal.AMBER_SOFT, Pal.AMBER)
        battWarn.visibility = View.GONE
        battWarnView = battWarn

        val (t1, v1) = uiTile("🔊", "صدا")
        val (t2, v2) = uiTile("🔒", "قفل")
        val (t3, v3) = uiTile("📱", "صفحه")
        val (t4, v4) = uiTile("🔋", "باتری")
        volV = v1
        lockV = v2
        screenV = v3
        battV = v4

        val sb = SeekBar(this)
        sb.max = 100
        sb.layoutDirection = View.LAYOUT_DIRECTION_LTR
        sb.progressTintList = ColorStateList.valueOf(Pal.PRIMARY)
        sb.thumbTintList = ColorStateList.valueOf(Pal.PRIMARY)
        sb.setPadding(dp(20), dp(16), dp(20), dp(8))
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

        val schedStartEdit = uiInput("ساعت شروع (۰-۲۳)")
        schedStartEdit.inputType = InputType.TYPE_CLASS_NUMBER
        val schedEndEdit = uiInput("ساعت پایان (۰-۲۳)")
        schedEndEdit.inputType = InputType.TYPE_CLASS_NUMBER
        val sv = uiText("—", 14f, color = Pal.MUTED)
        schedView = sv
        val lv = uiText("—", 13f, color = Pal.MUTED)
        logView = lv

        setContentView(screen("کنترل گوشی فرزند", prefs.childIp) {
            addView(chip)
            addView(warn)
            addView(battWarn)
            addView(uiRow(t1, t2))
            addView(uiRow(t3, t4))

            addView(uiCard {
                addView(uiText("🔊 کنترل صدا", 17f, true, top = 0))
                addView(sb)
                addView(uiRow(
                    uiButton("➖ کمتر", ST_SOFT) { send("a=voldown") },
                    uiButton("➕ بیشتر", ST_SOFT) { send("a=volup") }
                ))
                addView(uiRow(
                    uiButton("🔇 بی‌صدا", ST_SOFT) { send("a=mute") },
                    uiButton("🔊 باصدا", ST_SOFT) { send("a=unmute") }
                ))
            })

            addView(uiCard {
                addView(uiText("🔒 قفل صفحه", 17f, true, top = 0))
                addView(uiRow(
                    uiButton("🔒 قفل کن", ST_DANGER) { send("a=lock") },
                    uiButton("🔓 باز کن", ST_SUCCESS) { send("a=unlock") }
                ))
            })

            addView(uiCard {
                addView(uiText("⏰ قفل خودکار زمان‌بندی‌شده", 17f, true, top = 0))
                addView(sv)
                addView(uiRow(schedStartEdit, schedEndEdit))
                addView(uiButton("ذخیره زمان‌بندی", ST_SOFT) {
                    val s = Util.fixDigits(schedStartEdit.text.toString()).trim().toIntOrNull()
                    val e = Util.fixDigits(schedEndEdit.text.toString()).trim().toIntOrNull()
                    if (s == null || e == null || s !in 0..23 || e !in 0..23) {
                        Toast.makeText(this@ParentActivity, "ساعت باید بین ۰ تا ۲۳ باشد", Toast.LENGTH_SHORT).show()
                    } else {
                        send("a=schedule&s=$s&e=$e")
                    }
                })
                addView(uiButton("غیرفعال کردن زمان‌بندی", ST_SOFT) { send("a=schedule&s=-1&e=-1") })
            })

            addView(uiCard {
                addView(uiText("🕘 فعالیت‌های اخیر", 17f, true, top = 0))
                addView(lv)
            })

            addView(uiButton("تغییر مشخصات گوشی فرزند", ST_SOFT) {
                prefs.childIp = ""
                prefs.childCode = ""
                render()
            })
            addView(uiButton("درباره سازنده", ST_SOFT) {
                startActivity(Intent(this@ParentActivity, AboutActivity::class.java))
            })
            addView(uiButton("تغییر نقش این گوشی", ST_SOFT) { changeRole() })
        })
        send("a=status")
    }
}
