package com.edarabi.familylock

import android.app.Activity
import android.os.Bundle

class AboutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(screen("درباره سازنده 👤", "") {
            addView(uiCard {
                addView(uiText("قفل‌یار (FamilyLock)", 20f, true, top = 0))
                addView(uiText("طراحی و ساخت: اسماعیل", 16f, top = 8))
                addView(
                    uiText(
                        "یک ابزار خانوادگی ساده برای کنترل صدا و قفل گوشی فرزند، روی وای‌فای محلی، بدون اینترنت و بدون سرور خارجی.",
                        14f, color = Pal.MUTED, top = 8
                    )
                )
                addView(uiText("نسخه ۱.۰ — ۲۰۲۶", 13f, color = Pal.MUTED, top = 12))
            })
        })
    }
}
