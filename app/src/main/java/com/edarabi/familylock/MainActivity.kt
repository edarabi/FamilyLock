package com.edarabi.familylock

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout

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
        setContentView(screen("قفل‌یار 🔒", "کنترل ساده و امن گوشی فرزند، روی همان وای‌فای") {
            addView(uiText("این گوشی کدام نقش را دارد؟", 18f, true, top = 20))
            addView(roleCard("👨", "گوشی پدر", "کنترل می‌کند: صدا و قفل") {
                prefs.role = "parent"
                startActivity(Intent(this@MainActivity, ParentActivity::class.java))
                finish()
            })
            addView(roleCard("🧒", "گوشی فرزند", "کنترل می‌شود؛ اعلان «قفل‌یار فعال است» همیشه دیده می‌شود") {
                prefs.role = "child"
                startActivity(Intent(this@MainActivity, ChildActivity::class.java))
                finish()
            })
            addView(uiText("بدون اینترنت · بدون سرور · سبک", 13f, center = true, color = Pal.MUTED, top = 24))
        })
    }

    private fun roleCard(emoji: String, title: String, desc: String, onClick: () -> Unit): LinearLayout {
        val c = uiCard {
            addView(uiText(emoji, 44f, center = true, top = 0))
            addView(uiText(title, 20f, true, center = true, top = 4))
            addView(uiText(desc, 14f, center = true, color = Pal.MUTED, top = 4))
        }
        c.isClickable = true
        c.setOnClickListener { onClick() }
        return c
    }
}
