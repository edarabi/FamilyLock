package com.edarabi.familylock

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.telephony.SmsManager
import android.text.InputType
import android.view.View
import android.widget.CheckBox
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
    private var timerView: TextView? = null
    private var seek: SeekBar? = null
    private var dragging = false
    private var dayBoxes: List<Pair<Int, CheckBox>> = emptyList()
    private var daysInit = false
    private var polling = false
    private var discovering = false
    private var lastAutoDiscovery = 0L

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
        prefs.migrateLegacyChild()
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

    private fun current(): ChildEntry? {
        val list = prefs.children()
        if (list.isEmpty()) return null
        if (prefs.selectedChild !in list.indices) prefs.selectedChild = 0
        return list[prefs.selectedChild]
    }

    private fun send(body: String) {
        val c = current() ?: return
        Thread {
            val r = Client.call(this, c.ip, c.code, body)
            runOnUiThread { showStatus(r) }
        }.start()
    }

    private fun showStatus(r: Status) {
        val cv = connView ?: return
        if (!r.ok) {
            cv.text = "❌ " + r.error
            cv.background = uiBg(Pal.RED_SOFT, 20)
            cv.setTextColor(Pal.RED)
            maybeAutoDiscover()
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
            "فعال: ${daysText(r.schedDays)} از ساعت ${Util.hhmm(r.schedStart)} تا ${Util.hhmm(r.schedEnd)} قفل می‌شود"
        else "غیرفعال"
        if (!daysInit && dayBoxes.isNotEmpty()) {
            daysInit = true
            for ((bit, cb) in dayBoxes) cb.isChecked = ((r.schedDays shr bit) and 1) == 1
        }
        logView?.text = if (r.log.isEmpty()) "فعالیتی ثبت نشده" else r.log.joinToString("\n")
        timerView?.text = if (r.timerLeft >= 0) "فعال: ${r.timerLeft} دقیقه تا پایان مانده" else "غیرفعال"

        val s = seek
        if (s != null && !dragging) s.progress = r.vol
    }

    /** روزهای هفته به ترتیب نمایش (شنبه اول)؛ عدد = شمارهٔ بیت در ماسک (یکشنبه = ۰) */
    private val dayNames = listOf(
        6 to "شنبه", 0 to "یکشنبه", 1 to "دوشنبه", 2 to "سه‌شنبه",
        3 to "چهارشنبه", 4 to "پنجشنبه", 5 to "جمعه"
    )

    private fun daysText(mask: Int): String {
        if ((mask and 127) == 127) return "هر روز"
        return dayNames.filter { ((mask shr it.first) and 1) == 1 }.joinToString("، ") { it.second }
    }

    private fun render() {
        if (prefs.children().isEmpty()) renderForm(null) else renderPanel()
    }

    /** وقتی اتصال با آدرس ذخیره‌شده شکست خورد، خودکار (و با فاصله، نه هر بار) دنبال آدرس تازه بگرد */
    private fun maybeAutoDiscover() {
        if (discovering) return
        val now = System.currentTimeMillis()
        if (now - lastAutoDiscovery < 15_000) return
        lastAutoDiscovery = now
        discoverNow(silent = true)
    }

    private fun sendSms(c: ChildEntry, cmd: String) {
        if (c.phone.isEmpty()) return
        if (checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.SEND_SMS), 3)
            Toast.makeText(this, "مجوز پیامک را بده و دوباره بزن", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val tSec = (System.currentTimeMillis() / 1000).toString()
            val body = "FL $cmd $tSec ${Util.smsSig(c.code, cmd, tSec)}"
            SmsManager.getDefault().sendTextMessage(c.phone, null, body, null, null)
            Toast.makeText(this, "پیامک فرستاده شد", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "ارسال پیامک ناموفق بود", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
    }

    private fun discoverNow(silent: Boolean) {
        val idx = prefs.selectedChild
        val list = prefs.children()
        if (idx !in list.indices || discovering) return
        val c = list[idx]
        discovering = true
        if (!silent) Toast.makeText(this, "در حال جست‌وجوی گوشی فرزند در شبکه…", Toast.LENGTH_SHORT).show()
        var found = false
        Discovery.find(this, c.code, 5000, onFound = { ip ->
            found = true
            if (ip != c.ip) {
                prefs.updateChild(idx, c.name, ip, c.code, c.phone)
                Toast.makeText(this, "آدرس «${c.name}» خودکار پیدا و ذخیره شد", Toast.LENGTH_SHORT).show()
                send("a=status")
            }
        }, onDone = {
            discovering = false
            if (!silent && !found) {
                Toast.makeText(this, "گوشی فرزند در شبکه پیدا نشد؛ هر دو گوشی باید یک وای‌فای باشند", Toast.LENGTH_LONG).show()
            }
        })
    }

    private fun changeRole() {
        prefs.role = ""
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    // ---------------- افزودن / ویرایش گوشی فرزند ----------------

    private fun renderForm(editIndex: Int?) {
        connView = null; warnView = null; battWarnView = null
        volV = null; lockV = null; screenV = null; battV = null
        schedView = null; logView = null; timerView = null; seek = null
        dayBoxes = emptyList(); daysInit = false

        val list = prefs.children()
        val existing = editIndex?.let { if (it in list.indices) list[it] else null }

        val nameEdit = uiInput("اسم این گوشی (مثلاً پسر بزرگ)")
        nameEdit.setText(existing?.name ?: "")
        val ipEdit = uiInput("آدرس گوشی فرزند، مثل 192.168.1.20")
        ipEdit.setText(existing?.ip ?: "")
        val codeEdit = uiInput("کد جفت‌سازی ۸ رقمی")
        codeEdit.inputType = InputType.TYPE_CLASS_NUMBER
        codeEdit.setText(existing?.code ?: "")
        val phoneEdit = uiInput("شمارهٔ این گوشی (برای قفل/باز با پیامک، اختیاری)")
        phoneEdit.setText(existing?.phone ?: "")

        setContentView(
            screen(
                if (existing != null) "ویرایش گوشی فرزند" else "افزودن گوشی فرزند",
                "فقط یک بار برای هر گوشی لازم است"
            ) {
                addView(uiCard {
                    addView(uiText("۱. روی گوشی فرزند برنامه را در حالت «فرزند» باز کن.", 15f, top = 0))
                    addView(uiText("۲. آدرس و کد ۸ رقمی همان‌جا نوشته شده؛ اینجا وارد کن.", 15f))
                    addView(uiText("۳. هر دو گوشی باید به یک وای‌فای وصل باشند.", 15f))
                })
                addView(uiCard {
                    addView(nameEdit)
                    addView(ipEdit)
                    addView(codeEdit)
                    addView(phoneEdit)
                    addView(uiButton("ذخیره") {
                        val nm = nameEdit.text.toString().trim().ifEmpty { "فرزند ${list.size + 1}" }
                        val ip = Util.fixDigits(ipEdit.text.toString()).trim()
                        val code = Util.fixDigits(codeEdit.text.toString()).trim()
                        val phone = Util.fixDigits(phoneEdit.text.toString()).trim()
                        if (!Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(ip) || code.length != 8) {
                            Toast.makeText(this@ParentActivity, "آدرس یا کد درست نیست", Toast.LENGTH_SHORT).show()
                        } else {
                            if (existing != null && editIndex != null) {
                                prefs.updateChild(editIndex, nm, ip, code, phone)
                                prefs.selectedChild = editIndex
                            } else {
                                prefs.addChild(nm, ip, code, phone)
                            }
                            render()
                            send("a=status")
                        }
                    })
                })
                if (list.isNotEmpty()) {
                    addView(uiButton("انصراف", ST_SOFT) { render() })
                }
                addView(uiButton("درباره سازنده", ST_SOFT) {
                    startActivity(Intent(this@ParentActivity, AboutActivity::class.java))
                })
                addView(uiButton("تغییر نقش این گوشی", ST_SOFT) { changeRole() })
            }
        )
    }

    // ---------------- پنل کنترل ----------------

    private fun renderPanel() {
        val list = prefs.children()
        val cur = current() ?: return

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
        volV = v1; lockV = v2; screenV = v3; battV = v4

        val sb = SeekBar(this)
        sb.max = 100
        sb.layoutDirection = View.LAYOUT_DIRECTION_LTR
        sb.progressTintList = ColorStateList.valueOf(Pal.PRIMARY)
        sb.thumbTintList = ColorStateList.valueOf(Pal.PRIMARY)
        sb.setPadding(dp(20), dp(16), dp(20), dp(8))
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {}
            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                dragging = true
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                dragging = false
                send("a=vol&v=" + (seekBar?.progress ?: 0))
            }
        })
        seek = sb

        val schedStartEdit = uiInput("شروع، مثل 22 یا 22:30")
        schedStartEdit.inputType = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME
        val schedEndEdit = uiInput("پایان، مثل 7 یا 07:15")
        schedEndEdit.inputType = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME
        daysInit = false
        val boxes = dayNames.map { (bit, name) ->
            val cb = CheckBox(this)
            cb.text = name
            cb.textSize = 13f
            cb.isChecked = true
            bit to cb
        }
        dayBoxes = boxes
        val sv = uiText("—", 14f, color = Pal.MUTED)
        schedView = sv
        val lv = uiText("—", 13f, color = Pal.MUTED)
        logView = lv

        val timerMinEdit = uiInput("مثلاً ۶۰ (به دقیقه)")
        timerMinEdit.inputType = InputType.TYPE_CLASS_NUMBER
        val tv = uiText("—", 14f, color = Pal.MUTED)
        timerView = tv

        val emgEdit = uiInput("کد اضطراری (پیش‌فرض ۰۰۰۰۰۰)")
        emgEdit.inputType = InputType.TYPE_CLASS_NUMBER

        setContentView(screen("کنترل گوشی فرزند", cur.name) {
            addView(chip)
            addView(warn)
            addView(battWarn)

            addView(uiCard {
                addView(uiText("👨‍👩‍👧‍👦 گوشی‌های فرزند", 17f, true, top = 0))
                for ((i, c) in list.withIndex()) {
                    val sel = i == prefs.selectedChild
                    addView(uiText((if (sel) "✅ " else "📱 ") + c.name, 16f, sel, top = 12))
                    addView(uiRow(
                        uiButton(if (sel) "در حال نمایش" else "نمایش و کنترل این گوشی", if (sel) ST_OK else ST_SOFT) {
                            prefs.selectedChild = i
                            render()
                            send("a=status")
                        },
                        uiButton("✏️ ویرایش", ST_SOFT) { renderForm(i) }
                    ))
                    if (sel) {
                        addView(uiButton("🔎 پیدا کردن خودکار آدرس", ST_SOFT) { discoverNow(silent = false) })
                    }
                }
                addView(uiButton("➕ افزودن گوشی فرزند جدید", ST_SOFT) { renderForm(null) })
                if (list.size > 1) {
                    addView(uiButton("🗑️ حذف «${cur.name}»", ST_DANGER) {
                        AlertDialog.Builder(this@ParentActivity)
                            .setTitle("حذف گوشی فرزند")
                            .setMessage("مطمئنی «${cur.name}» از فهرست حذف شود؟")
                            .setPositiveButton("حذف") { _, _ ->
                                prefs.removeChild(prefs.selectedChild)
                                render()
                                send("a=status")
                            }
                            .setNegativeButton("انصراف", null)
                            .show()
                    })
                }
            })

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
                if (cur.phone.isNotEmpty()) {
                    addView(uiText("وقتی گوشی خودت روی وای‌فای خانه نیست، از این دو استفاده کن:", 13f, color = Pal.MUTED, top = 14))
                    addView(uiRow(
                        uiButton("📶 قفل با پیامک", ST_DANGER) { sendSms(cur, "LOCK") },
                        uiButton("📶 باز کردن با پیامک", ST_SUCCESS) { sendSms(cur, "UNLOCK") }
                    ))
                } else {
                    addView(
                        uiText(
                            "برای قفل/باز از راه دور (بدون وای‌فای)، شمارهٔ این گوشی را در «ویرایش» وارد کن.",
                            12f, color = Pal.MUTED, top = 10
                        )
                    )
                }
            })

            addView(uiCard {
                addView(uiText("⏰ قفل خودکار زمان‌بندی‌شده", 17f, true, top = 0))
                addView(uiText("ساعت و دقیقه و روزهای هفته قابل تنظیم است؛ مثلاً شب ۲۲:۳۰ تا صبح ۷", 13f, color = Pal.MUTED))
                addView(sv)
                addView(uiRow(schedStartEdit, schedEndEdit))
                addView(uiText("روزهایی که قفل خودکار اجرا شود:", 13f, color = Pal.MUTED, top = 10))
                addView(uiRow(boxes[0].second, boxes[1].second, boxes[2].second, boxes[3].second))
                addView(uiRow(boxes[4].second, boxes[5].second, boxes[6].second))
                addView(uiButton("ذخیره زمان‌بندی", ST_SOFT) {
                    val s = Util.parseTime(schedStartEdit.text.toString())
                    val e = Util.parseTime(schedEndEdit.text.toString())
                    var mask = 0
                    for ((bit, cb) in boxes) if (cb.isChecked) mask = mask or (1 shl bit)
                    if (s == null || e == null) {
                        Toast.makeText(this@ParentActivity, "ساعت را مثل 22 یا 22:30 وارد کن (۰ تا ۲۳)", Toast.LENGTH_SHORT).show()
                    } else if (s == e) {
                        Toast.makeText(this@ParentActivity, "شروع و پایان نباید یکی باشند", Toast.LENGTH_SHORT).show()
                    } else if (mask == 0) {
                        Toast.makeText(this@ParentActivity, "حداقل یک روز را انتخاب کن", Toast.LENGTH_SHORT).show()
                    } else {
                        send("a=schedule&s=$s&e=$e&d=$mask")
                    }
                })
                addView(uiButton("غیرفعال کردن زمان‌بندی", ST_SOFT) { send("a=schedule&s=-1&e=-1") })
            })

            addView(uiCard {
                addView(uiText("⏳ محدودیت زمانی استفاده (از الان)", 17f, true, top = 0))
                addView(
                    uiText(
                        "یک مدت بده (مثلاً ۶۰ دقیقه)؛ بعد از تمام‌شدنش، گوشی خودکار قفل می‌شود و پیام «مدت مجاز استفاده به پایان رسیده» نشان داده می‌شود، تا خودت باز کنی یا کد اضطراری زده شود.",
                        13f, color = Pal.MUTED
                    )
                )
                addView(tv)
                addView(timerMinEdit)
                addView(uiButton("⏳ شروع محدودیت از همین لحظه") {
                    val m = Util.fixDigits(timerMinEdit.text.toString()).trim().toIntOrNull()
                    if (m == null || m <= 0) {
                        Toast.makeText(this@ParentActivity, "یک عدد دقیقه معتبر وارد کن", Toast.LENGTH_SHORT).show()
                    } else {
                        send("a=timer&m=$m")
                    }
                })
                addView(uiButton("لغو محدودیت زمانی", ST_SOFT) { send("a=timer&m=0") })
            })

            addView(uiCard {
                addView(uiText("🆘 کد اضطراری گوشی فرزند", 17f, true, top = 0))
                addView(
                    uiText(
                        "همین کد روی صفحهٔ قفل گوشی فرزند کار می‌کند و قفل را باز نگه می‌دارد؛ پیش‌فرض ۰۰۰۰۰۰ است. از اینجا می‌توانی عوضش کنی.",
                        13f, color = Pal.MUTED
                    )
                )
                addView(emgEdit)
                addView(uiButton("ارسال کد اضطراری جدید به گوشی فرزند", ST_SOFT) {
                    val v = Util.fixDigits(emgEdit.text.toString()).trim()
                    if (v.length < 4 || v.length > 32 || !v.all { it in '0'..'9' }) {
                        Toast.makeText(this@ParentActivity, "کد باید فقط رقم باشد (۴ تا ۳۲ رقم)", Toast.LENGTH_SHORT).show()
                    } else {
                        send("a=setemg&c=$v")
                        Toast.makeText(this@ParentActivity, "کد اضطراری ارسال شد", Toast.LENGTH_SHORT).show()
                    }
                })
            })

            addView(uiCard {
                addView(uiText("🕘 فعالیت‌های اخیر", 17f, true, top = 0))
                addView(lv)
            })

            addView(uiButton("درباره سازنده", ST_SOFT) {
                startActivity(Intent(this@ParentActivity, AboutActivity::class.java))
            })
            addView(uiButton("تغییر نقش این گوشی", ST_SOFT) { changeRole() })
        })
        send("a=status")
    }
}
