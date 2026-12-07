package com.edarabi.familylock

import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** صفحه‌ای که روی قفل نمایش داده می‌شود: «به دستور پدرت گوشی قفل شده ❤️» */
class LockMessageActivity : Activity() {

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.gravity = Gravity.CENTER
        root.setPadding(dp(32), dp(32), dp(32), dp(32))
        root.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor("#1B1B2F"), Color.parseColor("#3B2A5E"))
        )

        val msg = intent.getStringExtra("msg") ?: ChildService.MSG
        root.addView(uiText("🔒", 80f, center = true, color = Color.WHITE, top = 0))
        root.addView(uiText(msg, 28f, true, center = true, color = Color.WHITE, top = 16))
        root.addView(
            uiText("وقتی پدر قفل را باز کند، دوباره می‌توانی از گوشی استفاده کنی", 14f, center = true,
                color = Color.parseColor("#C7D2FE"), top = 20)
        )

        val emergency = TextView(this)
        emergency.text = "ورود با کد اضطراری"
        emergency.textSize = 13f
        emergency.setTextColor(Color.parseColor("#9CA3AF"))
        emergency.gravity = Gravity.CENTER
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(40)
        emergency.layoutParams = lp
        emergency.setOnClickListener { askEmergencyCode() }
        root.addView(emergency)

        setContentView(
            root,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        Handler(Looper.getMainLooper()).postDelayed({ finish() }, 28_000)
    }

    private fun askEmergencyCode() {
        val et = EditText(this)
        et.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        AlertDialog.Builder(this)
            .setTitle("کد اضطراری را وارد کن")
            .setView(et)
            .setPositiveButton("باز کن") { _, _ ->
                val prefs = Prefs(this)
                if (Util.fixDigits(et.text.toString()).trim() == prefs.emergencyCode) {
                    prefs.locked = false
                    prefs.addLog("باز شد با کد اضطراری")
                    try {
                        getSystemService(NotificationManager::class.java).cancel(2)
                    } catch (e: Exception) {
                    }
                    finish()
                } else {
                    Toast.makeText(this, "کد اشتباه است", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    override fun onStop() {
        super.onStop()
        finish()
    }
}
