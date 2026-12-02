package com.edarabi.familylock

import android.app.Activity
import android.content.Intent
import android.os.Bundle

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        when (prefs.role) {
            "parent" -> {
                startActivity(Intent(this, ParentActivity::class.java))
                finish()
                return
            }
            "child" -> {
                startActivity(Intent(this, ChildActivity::class.java))
                finish()
                return
            }
        }
        setContentView(screen {
            addView(uiText("قفل‌یار", 30f, true, center = true))
            addView(uiText("این گوشی کدام نقش را دارد؟", 18f, center = true))
            addView(uiButton("👨 این گوشی «پدر» است (کنترل می‌کند)") {
                prefs.role = "parent"
                startActivity(Intent(this@MainActivity, ParentActivity::class.java))
                finish()
            })
            addView(uiButton("🧒 این گوشی «فرزند» است (کنترل می‌شود)") {
                prefs.role = "child"
                startActivity(Intent(this@MainActivity, ChildActivity::class.java))
                finish()
            })
        })
    }
}
