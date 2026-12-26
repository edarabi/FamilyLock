package com.edarabi.familylock

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.telephony.SmsManager
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.net.URLEncoder

class ParentActivity : Activity() {

    private lateinit var prefs: Prefs
    private val h = Handler(Looper.getMainLooper())

    /** صفحه‌ی فعلی پنل: home, volume, schedule, timer, emergency, message, log, phones */
    private var page = "home"
    private var inForm = false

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
    private var capView: TextView? = null
    private var msgManualEdit: EditText? = null
    private var msgTimerEdit: EditText? = null
    private var msgSchedEdit: EditText? = null
    private var dayBoxes: List<Pair<Int, CheckBox>> = emptyList()
    private var daysInit = false
    private var msgInit = false
    private var dragging = false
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
        if (!prefs.nidSet) renderNid() else render()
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

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (!prefs.nidSet) {
            super.onBackPressed()
        } else if (inForm && prefs.children().isNotEmpty()) {
            render()
        } else if (!inForm && page != "home" && prefs.children().isNotEmpty()) {
            go("home")
        } else {
            super.onBackPressed()
        }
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

    private fun daysText(mask: Int): String {
        if ((mask and 127) == 127) return "هر روز"
        return dayNames.filter { ((mask shr it.first) and 1) == 1 }.joinToString("، ") { it.second }
    }

    /** روزهای هفته به ترتیب نمایش (شنبه اول)؛ عدد = شمارهٔ بیت در ماسک (یکشنبه = ۰) */
    private val dayNames = listOf(
        6 to "شنبه", 0 to "یکشنبه", 1 to "دوشنبه", 2 to "سه‌شنبه",
        3 to "چهارشنبه", 4 to "پنجشنبه", 5 to "جمعه"
    )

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

        volV?.text = "${r.vol}٪${if (r.muted) " 🔇" else ""}${if (r.volCap >= 0) " 🔒" else ""}"
        capView?.text = if (r.volCap >= 0)
            "فعال: فرزند نمی‌تواند صدا را بیشتر از ${r.volCap}٪ کند"
        else "غیرفعال"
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

        if (!msgInit && msgManualEdit != null) {
            msgInit = true
            msgManualEdit?.setText(r.msgManual)
            msgTimerEdit?.setText(r.msgTimer)
            msgSchedEdit?.setText(r.msgSched)
        }

        val s = seek
        if (s != null && !dragging) s.progress = r.vol
    }

    private fun render() {
        if (prefs.children().isEmpty()) renderForm(null) else renderPanel()
    }

    private fun go(p: String) {
        page = p
        renderPanel()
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

    private fun resetRefs() {
        connView = null; warnView = null; battWarnView = null
        volV = null; lockV = null; screenV = null; battV = null
        schedView = null; logView = null; timerView = null; seek = null; capView = null
        msgManualEdit = null; msgTimerEdit = null; msgSchedEdit = null
        dayBoxes = emptyList(); daysInit = false; msgInit = false
    }

    // ---------------- کد ملی برای بازیابی رمز (یک بار) ----------------

    private fun renderNid() {
        resetRefs()
        inForm = true
        val et = uiInput("کد ملی ۱۰ رقمی")
        et.inputType = InputType.TYPE_CLASS_NUMBER
        setContentView(screen("کد ملی برای بازیابی رمز 🆔", "فقط یک بار لازم است") {
            addView(uiCard {
                addView(uiText("اگر رمز ورود برنامه را فراموش کنی، با همین کد ملی می‌توانی رمز جدید بگذاری.", 15f, top = 0))
                addView(
                    uiText(
                        "کد ملی فقط به صورت رمزشده (هش) روی همین گوشی نگه داشته می‌شود و جایی فرستاده نمی‌شود.",
                        13f, color = Pal.MUTED
                    )
                )
                addView(et)
                addView(uiButton("ذخیره و ادامه") {
                    val v = Util.fixDigits(et.text.toString()).trim()
                    if (!Util.validNationalId(v)) {
                        Toast.makeText(this@ParentActivity, "کد ملی درست نیست", Toast.LENGTH_SHORT).show()
                    } else {
                        prefs.setNid(v)
                        render()
                    }
                })
            })
        })
    }

    // ---------------- افزودن / ویرایش گوشی فرزند ----------------

    private fun renderForm(editIndex: Int?) {
        resetRefs()
        inForm = true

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

    // ---------------- پنل کنترل: صفحهٔ اصلی و زیرصفحه‌ها ----------------

    private fun renderPanel() {
        resetRefs()
        inForm = false
        if (current() == null) {
            renderForm(null)
            return
        }
        when (page) {
            "volume" -> pageVolume()
            "schedule" -> pageSchedule()
            "timer" -> pageTimer()
            "emergency" -> pageEmergency()
            "message" -> pageMessage()
            "log" -> pageLog()
            "phones" -> pagePhones()
            else -> {
                page = "home"
                pageHome()
            }
        }
    }

    /** قالب زیرصفحه‌ها: سربرگ، دکمهٔ بازگشت، نوار اتصال، سپس محتوا */
    private fun subPage(title: String, content: LinearLayout.() -> Unit) {
        val cur = current() ?: return
        val chip = uiChip("در حال اتصال…", Pal.AMBER_SOFT, Pal.AMBER)
        connView = chip
        setContentView(screen(title, cur.name) {
            addView(uiButton("⬅️ بازگشت", ST_SOFT) { go("home") })
            addView(chip)
            content()
        })
        send("a=status")
    }

    /** ردیف افقی کارت‌های فرزندان؛ لمس هر کارت آن فرزند را انتخاب می‌کند */
    private fun childStrip(list: List<ChildEntry>): HorizontalScrollView {
        val sv = HorizontalScrollView(this)
        sv.isHorizontalScrollBarEnabled = false
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(0, dp(12), 0, dp(4))
        for ((i, c) in list.withIndex()) {
            val sel = i == prefs.selectedChild
            val card = LinearLayout(this)
            card.orientation = LinearLayout.VERTICAL
            card.gravity = Gravity.CENTER
            card.background = uiBg(if (sel) Pal.PRIMARY else Color.WHITE, 16)
            card.elevation = dp(2).toFloat()
            card.setPadding(dp(20), dp(10), dp(20), dp(10))
            card.addView(uiText("🧒", 24f, center = true, top = 0))
            card.addView(uiText(c.name, 13f, true, center = true, color = if (sel) Color.WHITE else Pal.TEXT, top = 2))
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.setMargins(dp(4), dp(2), dp(4), dp(4))
            card.layoutParams = lp
            card.isClickable = true
            card.setOnClickListener {
                prefs.selectedChild = i
                go("home")
            }
            row.addView(card)
        }
        val add = LinearLayout(this)
        add.orientation = LinearLayout.VERTICAL
        add.gravity = Gravity.CENTER
        add.background = uiBg(Pal.SOFT, 16)
        add.setPadding(dp(20), dp(10), dp(20), dp(10))
        add.addView(uiText("➕", 24f, center = true, top = 0))
        add.addView(uiText("افزودن", 13f, true, center = true, color = Pal.PRIMARY, top = 2))
        val alp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        alp.setMargins(dp(4), dp(2), dp(4), dp(4))
        add.layoutParams = alp
        add.isClickable = true
        add.setOnClickListener { renderForm(null) }
        row.addView(add)
        sv.addView(row)
        return sv
    }

    private class Tile(val emoji: String, val title: String, val action: () -> Unit)

    private fun menuGrid(items: List<Tile>): LinearLayout {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        for (pair in items.chunked(2)) {
            val a = uiMenuTile(pair[0].emoji, pair[0].title, pair[0].action)
            val b: View = if (pair.size > 1) uiMenuTile(pair[1].emoji, pair[1].title, pair[1].action) else View(this)
            col.addView(uiRow(a, b))
        }
        col.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        return col
    }

    private fun pageHome() {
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

        setContentView(screen("قفل‌یار", "کنترل «${cur.name}»") {
            addView(chip)
            addView(warn)
            addView(battWarn)

            addView(childStrip(list))

            addView(uiRow(t1, t2))
            addView(uiRow(t3, t4))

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

            addView(menuGrid(listOf(
                Tile("🔊", "کنترل صدا") { go("volume") },
                Tile("⏰", "قفل زمان‌بندی‌شده") { go("schedule") },
                Tile("⏳", "محدودیت زمانی") { go("timer") },
                Tile("📝", "متن صفحهٔ قفل") { go("message") },
                Tile("🆘", "کد اضطراری") { go("emergency") },
                Tile("🕘", "فعالیت‌های اخیر") { go("log") },
                Tile("👨‍👩‍👧‍👦", "گوشی‌های فرزند") { go("phones") },
                Tile("👤", "درباره سازنده") {
                    startActivity(Intent(this@ParentActivity, AboutActivity::class.java))
                }
            )))

            addView(uiButton("تغییر نقش این گوشی", ST_SOFT) { changeRole() })
        })
        send("a=status")
    }

    private fun pageVolume() {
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
        val (t1, v1) = uiTile("🔊", "صدای فعلی")
        volV = v1
        val cv = uiText("—", 14f, true, top = 8)
        capView = cv
        subPage("🔊 کنترل صدا") {
            addView(uiRow(t1))
            addView(uiCard {
                addView(uiText("🔒 سقف صدا", 17f, true, top = 0))
                addView(
                    uiText(
                        "وقتی روشن باشد، هر صدایی که از اینجا می‌گذاری سقف می‌شود و فرزند نمی‌تواند با دکمه‌های گوشی یا تنظیمات آن را بالاتر ببرد. کم کردن برایش آزاد است.",
                        13f, color = Pal.MUTED, top = 6
                    )
                )
                addView(cv)
                addView(uiRow(
                    uiButton("🔒 روشن (سقف = صدای فعلی)", ST_DANGER) { send("a=volcap&on=1") },
                    uiButton("🔓 برداشتن سقف", ST_SUCCESS) { send("a=volcap&on=0") }
                ))
            })
            addView(uiCard {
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
        }
    }

    private fun pageSchedule() {
        val schedStartEdit = uiInput("شروع، مثل 22 یا 22:30")
        schedStartEdit.inputType = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME
        val schedEndEdit = uiInput("پایان، مثل 7 یا 07:15")
        schedEndEdit.inputType = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME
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

        subPage("⏰ قفل زمان‌بندی‌شده") {
            addView(uiCard {
                addView(uiText("ساعت و دقیقه و روزهای هفته قابل تنظیم است؛ مثلاً شب ۲۲:۳۰ تا صبح ۷", 13f, color = Pal.MUTED, top = 0))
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
        }
    }

    private fun pageTimer() {
        val timerMinEdit = uiInput("مثلاً ۶۰ (به دقیقه)")
        timerMinEdit.inputType = InputType.TYPE_CLASS_NUMBER
        val tv = uiText("—", 14f, color = Pal.MUTED)
        timerView = tv
        subPage("⏳ محدودیت زمانی استفاده") {
            addView(uiCard {
                addView(
                    uiText(
                        "یک مدت بده (مثلاً ۶۰ دقیقه)؛ بعد از تمام‌شدنش، گوشی خودکار قفل می‌شود و پیام «مدت مجاز استفاده به پایان رسیده» نشان داده می‌شود، تا خودت باز کنی یا کد اضطراری زده شود.",
                        13f, color = Pal.MUTED, top = 0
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
        }
    }

    private fun pageEmergency() {
        val emgEdit = uiInput("کد اضطراری (پیش‌فرض ۰۰۰۰۰۰)")
        emgEdit.inputType = InputType.TYPE_CLASS_NUMBER
        subPage("🆘 کد اضطراری") {
            addView(uiCard {
                addView(
                    uiText(
                        "همین کد روی صفحهٔ قفل گوشی فرزند کار می‌کند و قفل را باز نگه می‌دارد؛ پیش‌فرض ۰۰۰۰۰۰ است. از اینجا می‌توانی عوضش کنی.",
                        13f, color = Pal.MUTED, top = 0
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
        }
    }

    private fun msgInput(hint: String): EditText {
        val e = uiInput(hint)
        e.layoutDirection = View.LAYOUT_DIRECTION_RTL
        e.textDirection = View.TEXT_DIRECTION_RTL
        e.textSize = 16f
        e.filters = arrayOf(InputFilter.LengthFilter(60))
        return e
    }

    private fun sendMsg(kind: String, edit: EditText) {
        val text = edit.text.toString().trim()
        send("a=setmsg&k=$kind&t=" + URLEncoder.encode(text, "UTF-8"))
        Toast.makeText(
            this,
            if (text.isEmpty()) "متن پیش‌فرض برگردانده شد" else "متن ارسال شد",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun pageMessage() {
        val e1 = msgInput(ChildService.MSG)
        val e2 = msgInput(ChildService.MSG_TIMER)
        val e3 = msgInput(ChildService.MSG_SCHEDULE)
        msgManualEdit = e1; msgTimerEdit = e2; msgSchedEdit = e3
        subPage("📝 متن صفحهٔ قفل") {
            addView(uiCard {
                addView(
                    uiText(
                        "متنی که فرزند روی صفحهٔ قفل می‌بیند. اگر خالی بگذاری، متن پیش‌فرض (که در کادر کم‌رنگ نوشته شده) نشان داده می‌شود. حداکثر ۶۰ نویسه.",
                        13f, color = Pal.MUTED, top = 0
                    )
                )
            })
            addView(uiCard {
                addView(uiText("🔒 وقتی پدر قفل می‌کند (یا با پیامک)", 15f, true, top = 0))
                addView(e1)
                addView(uiRow(
                    uiButton("ذخیره", ST_PRIMARY) { sendMsg("manual", e1) },
                    uiButton("پیش‌فرض", ST_SOFT) { e1.setText(""); sendMsg("manual", e1) }
                ))
            })
            addView(uiCard {
                addView(uiText("⏳ وقتی مدت محدودیت تمام می‌شود", 15f, true, top = 0))
                addView(e2)
                addView(uiRow(
                    uiButton("ذخیره", ST_PRIMARY) { sendMsg("timer", e2) },
                    uiButton("پیش‌فرض", ST_SOFT) { e2.setText(""); sendMsg("timer", e2) }
                ))
            })
            addView(uiCard {
                addView(uiText("🌙 وقتی قفل زمان‌بندی‌شده اجرا می‌شود", 15f, true, top = 0))
                addView(e3)
                addView(uiRow(
                    uiButton("ذخیره", ST_PRIMARY) { sendMsg("sched", e3) },
                    uiButton("پیش‌فرض", ST_SOFT) { e3.setText(""); sendMsg("sched", e3) }
                ))
            })
        }
    }

    private fun pageLog() {
        val lv = uiText("—", 13f, color = Pal.MUTED, top = 0)
        logView = lv
        subPage("🕘 فعالیت‌های اخیر") {
            addView(uiCard { addView(lv) })
        }
    }

    private fun pagePhones() {
        val list = prefs.children()
        val cur = current() ?: return
        subPage("👨‍👩‍👧‍👦 گوشی‌های فرزند") {
            addView(uiCard {
                for ((i, c) in list.withIndex()) {
                    val sel = i == prefs.selectedChild
                    addView(uiText((if (sel) "✅ " else "📱 ") + c.name, 16f, sel, top = if (i == 0) 0 else 14))
                    addView(uiRow(
                        uiButton(if (sel) "در حال نمایش" else "نمایش و کنترل", if (sel) ST_OK else ST_SOFT) {
                            prefs.selectedChild = i
                            go("phones")
                        },
                        uiButton("✏️ ویرایش", ST_SOFT) { renderForm(i) }
                    ))
                    addView(uiButton("🔑 کد بازیابی رمز این گوشی", ST_SOFT) {
                        AlertDialog.Builder(this@ParentActivity)
                            .setTitle("کد بازیابی رمز «${c.name}»")
                            .setMessage(
                                "‪${c.code}‬\n\n" +
                                    "اگر فرزند رمز ورود برنامه را فراموش کرد: در گوشی او «رمز را فراموش کردم» را بزن و این کد را وارد کن تا رمز جدید بگذارد.\n" +
                                    "این کد را به فرزند نده."
                            )
                            .setPositiveButton("باشه", null)
                            .show()
                    })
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
                                go("phones")
                            }
                            .setNegativeButton("انصراف", null)
                            .show()
                    })
                }
            })
        }
    }
}
