package com.edarabi.familylock

import android.app.Activity
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView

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

        val tv = TextView(this)
        tv.text = ChildService.MSG
        tv.textSize = 30f
        tv.setTextColor(Color.WHITE)
        tv.gravity = Gravity.CENTER
        tv.textDirection = View.TEXT_DIRECTION_RTL
        tv.setPadding(dp(32), dp(32), dp(32), dp(32))

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.parseColor("#1B1B2F"))
        root.addView(
            tv,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        setContentView(root)

        Handler(Looper.getMainLooper()).postDelayed({ finish() }, 4500)
    }

    override fun onStop() {
        super.onStop()
        finish()
    }
}
