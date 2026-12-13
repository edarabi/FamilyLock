package com.edarabi.familylock

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.Toast

/** رمز ورود به برنامه؛ تنها نقطه ورود (Launcher) است */
class AppLockActivity : Activity() {
    private lateinit var prefs: Prefs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        if (!prefs.pinSet) renderSetup() else renderEnter()
    }

    private fun proceed() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private fun renderSetup() {
        val p1 = uiInput("رمز عددی (حداقل ۴ رقم)")
        p1.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        val p2 = uiInput("تکرار رمز")
        p2.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        setContentView(screen("تنظیم رمز برنامه 🔑", "این رمز هر بار هنگام باز کردن برنامه لازم است") {
            addView(uiCard {
                addView(p1)
                addView(p2)
                addView(uiButton("تنظیم و ادامه") {
                    val a = Util.fixDigits(p1.text.toString()).trim()
                    val b = Util.fixDigits(p2.text.toString()).trim()
                    if (a.length < 4) {
                        Toast.makeText(this@AppLockActivity, "رمز باید حداقل ۴ رقم باشد", Toast.LENGTH_SHORT).show()
                    } else if (a != b) {
                        Toast.makeText(this@AppLockActivity, "دو رمز یکسان نیستند", Toast.LENGTH_SHORT).show()
                    } else {
                        prefs.setPin(a)
                        proceed()
                    }
                })
            })
        })
    }

    private fun renderEnter() {
        val p = uiInput("رمز برنامه")
        p.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        setContentView(screen("قفل‌یار 🔒", "برای ادامه رمز را وارد کن") {
            addView(uiCard {
                addView(p)
                addView(uiButton("ورود") {
                    val v = Util.fixDigits(p.text.toString()).trim()
                    if (prefs.checkPin(v)) proceed()
                    else Toast.makeText(this@AppLockActivity, "رمز اشتباه است", Toast.LENGTH_SHORT).show()
                })
                addView(uiButton("رمز را فراموش کردم", ST_SOFT) { forgot() })
            })
        })
    }

    /** گوشی پدر: بازیابی رمز با کد ملی ثبت‌شده (۵ تلاش اشتباه = ۱۵ دقیقه قفل) */
    private fun forgotNid() {
        val left = prefs.nidLockLeftMs()
        if (left > 0) {
            Toast.makeText(this, "تلاش اشتباه زیاد بود؛ ${left / 60_000 + 1} دقیقه دیگر دوباره امتحان کن", Toast.LENGTH_LONG).show()
            return
        }
        val et = EditText(this)
        et.inputType = InputType.TYPE_CLASS_NUMBER
        AlertDialog.Builder(this)
            .setTitle("کد ملی را وارد کن")
            .setMessage("همان کد ملی‌ای که هنگام نصب در این گوشی ثبت کردی.")
            .setView(et)
            .setPositiveButton("تأیید") { _, _ ->
                if (prefs.nidLockLeftMs() > 0) {
                    Toast.makeText(this, "فعلاً قفل است؛ بعداً امتحان کن", Toast.LENGTH_SHORT).show()
                } else if (prefs.checkNid(Util.fixDigits(et.text.toString()).trim())) {
                    prefs.nidOk()
                    prefs.pinHash = ""
                    renderSetup()
                } else {
                    prefs.nidFail()
                    Toast.makeText(this, "کد ملی اشتباه است", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun forgot() {
        if (prefs.nidSet && prefs.role != "child") {
            forgotNid()
            return
        }
        if (prefs.role.isEmpty()) {
            prefs.pinHash = ""
            renderSetup()
            return
        }
        val recoveryIsChild = prefs.role == "child"
        // گوشی پدر: کد ۸ رقمی هر یک از گوشی‌های فرزند ثبت‌شده کافی است (نه فقط فیلد قدیمی)
        val expectedCodes: List<String> =
            if (recoveryIsChild) listOf(prefs.code)
            else prefs.children().map { it.code } + listOf(prefs.childCode)
        val et = EditText(this)
        et.inputType = InputType.TYPE_CLASS_NUMBER
        AlertDialog.Builder(this)
            .setTitle(if (recoveryIsChild) "کد بازیابی را وارد کن" else "کد ۸ رقمی یکی از گوشی‌های فرزند را وارد کن")
            .setMessage(
                if (recoveryIsChild) "کد را از گوشی پدر بگیر: «گوشی‌های فرزند» ← «🔑 کد بازیابی رمز این گوشی»."
                else "همان کدی که هنگام افزودن گوشی فرزند وارد کردی."
            )
            .setView(et)
            .setPositiveButton("تأیید") { _, _ ->
                val typed = Util.fixDigits(et.text.toString()).trim()
                if (typed.isNotEmpty() && expectedCodes.any { it.isNotEmpty() && Util.same(it, typed) }) {
                    prefs.pinHash = ""
                    renderSetup()
                } else {
                    Toast.makeText(this, "کد اشتباه است", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }
}
