package com.edarabi.familylock

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.widget.EditText
import android.widget.Toast

class ChildActivity : Activity() {

    private lateinit var prefs: Prefs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
    }

    override fun onResume() {
        super.onResume()
        startSvc()
        render()
    }

    private fun startSvc() {
        val i = Intent(this, ChildService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
        } catch (e: Exception) {
        }
    }

    private fun adminName() = ComponentName(this, LockAdmin::class.java)

    private fun adminOk(): Boolean =
        (getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager).isAdminActive(adminName())

    private fun overlayOk(): Boolean = Settings.canDrawOverlays(this)

    private fun batteryOk(): Boolean =
        (getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(packageName)

    private fun notifOk(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun smsOk(): Boolean =
        checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED

    private fun mark(ok: Boolean) = if (ok) "✅ " else "⚠️ "

    private fun style(ok: Boolean) = if (ok) ST_OK else ST_WARN

    // ---------------- ظاهر آیکون (بدون مخفی‌کردن کامل) ----------------

    private fun aliasComponent(name: String) = ComponentName(packageName, "$packageName.$name")

    private fun disguiseOn(): Boolean =
        packageManager.getComponentEnabledSetting(aliasComponent("LauncherDisguise")) ==
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    private fun setDisguise(on: Boolean) {
        val pm = packageManager
        pm.setComponentEnabledSetting(
            aliasComponent("LauncherDefault"),
            if (on) PackageManager.COMPONENT_ENABLED_STATE_DISABLED else PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP
        )
        pm.setComponentEnabledSetting(
            aliasComponent("LauncherDisguise"),
            if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP
        )
    }

    /** وقتی گوشی پدر قبلاً وصل شده، تغییرات حساس فقط با کد جفت‌سازی ممکن است */
    private fun guarded(action: () -> Unit) {
        if (!prefs.paired) {
            action()
            return
        }
        val et = EditText(this)
        et.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        AlertDialog.Builder(this)
            .setTitle("برای تغییر، کد فعلیِ (قبلی) جفت‌سازی را وارد کن")
            .setView(et)
            .setPositiveButton("تأیید") { _, _ ->
                if (Util.fixDigits(et.text.toString()).trim() == prefs.code) {
                    action()
                } else {
                    Toast.makeText(this, "کد اشتباه است", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun render() {
        val ip = Util.localIp()
        val a = adminOk()
        val o = overlayOk()
        val b = batteryOk()
        val n = notifOk()
        val sms = smsOk()
        val count = listOf(a, o, b, n, sms).count { it }
        val dis = disguiseOn()

        setContentView(screen("گوشی فرزند 🧒", "این گوشی از طرف گوشی پدر کنترل می‌شود") {
            addView(uiCard {
                addView(uiText("📡 آدرس این گوشی در شبکه", 14f, color = Pal.MUTED, top = 0))
                addView(
                    uiText(
                        if (ip.isEmpty()) "به وای‌فای وصل نیست" else ip,
                        if (ip.isEmpty()) 18f else 28f, true,
                        center = true, ltr = ip.isNotEmpty(), color = Pal.PRIMARY, top = 6
                    )
                )
            })

            addView(uiCard {
                if (prefs.paired) {
                    addView(uiText("🔐 کد جفت‌سازی", 14f, color = Pal.MUTED, top = 0))
                    addView(uiChip("✅ گوشی پدر جفت شده است؛ کد برای امنیت پنهان شد", Pal.GREEN_SOFT, Pal.GREEN))
                } else {
                    addView(uiText("🔐 این کد را در گوشی پدر وارد کن", 14f, color = Pal.MUTED, top = 0))
                    addView(
                        uiText(
                            prefs.code.chunked(4).joinToString("  "),
                            34f, true, center = true, ltr = true, color = Pal.TEXT, top = 6
                        )
                    )
                }
                addView(uiButton("ساخت کد جدید", ST_SOFT) {
                    guarded {
                        prefs.code = Util.newCode()
                        render()
                        Toast.makeText(
                            this@ChildActivity,
                            "کد جدید ساخته شد؛ همین کد را در گوشی پدر هم دوباره وارد کن",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                })
            })

            addView(uiCard {
                addView(uiText("🆘 کد اضطراری باز کردن قفل", 14f, color = Pal.MUTED, top = 0))
                addView(
                    uiText(
                        "این کد روی صفحه قفل همین گوشی کار می‌کند، بدون نیاز به گوشی پدر. فقط به فرد قابل‌اعتماد (مثل مادر) بده.",
                        13f, color = Pal.MUTED
                    )
                )
                addView(
                    uiText(
                        prefs.emergencyCode.chunked(4).joinToString("  "),
                        28f, true, center = true, ltr = true, top = 6
                    )
                )
                addView(uiButton("ساخت کد اضطراری جدید", ST_SOFT) {
                    guarded {
                        prefs.emergencyCode = Util.newCode()
                        render()
                        Toast.makeText(this@ChildActivity, "کد اضطراری جدید ساخته شد", Toast.LENGTH_SHORT).show()
                    }
                })
            })

            addView(uiCard {
                addView(uiText("🎭 ظاهر آیکون برنامه", 17f, true, top = 0))
                addView(
                    uiText(
                        "با فعال‌کردن این گزینه، آیکون و نام برنامه به یک اسم خنثی («${getString(R.string.disguise_name)}») تغییر می‌کند تا کمتر جلب توجه کند. اعلان «قفل‌یار فعال است» باز هم همیشه دیده می‌شود.",
                        13f, color = Pal.MUTED
                    )
                )
                addView(uiButton(mark(dis) + "ظاهر خنثی برای آیکون", style(dis)) {
                    guarded {
                        setDisguise(!dis)
                        render()
                    }
                })
            })

            addView(uiCard {
                addView(uiText("مجوزهای لازم", 17f, true, top = 0))
                if (count == 5) {
                    addView(uiChip("✅ همه مجوزها فعال است", Pal.GREEN_SOFT, Pal.GREEN))
                } else {
                    addView(uiChip("⚠️ $count از ۵ مجوز فعال است", Pal.AMBER_SOFT, Pal.AMBER))
                }
                addView(uiButton(mark(a) + "مجوز قفل صفحه (مدیر دستگاه)", style(a)) {
                    if (adminOk()) {
                        Toast.makeText(this@ChildActivity, "فعال است", Toast.LENGTH_SHORT).show()
                    } else {
                        val i = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                        i.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminName())
                        i.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "برای اینکه پدر بتواند صفحه را قفل کند")
                        startActivity(i)
                    }
                })
                addView(uiButton(mark(o) + "نمایش روی سایر برنامه‌ها (پیام قفل)", style(o)) {
                    try {
                        startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                        )
                    } catch (e: Exception) {
                        startActivity(Intent(Settings.ACTION_SETTINGS))
                    }
                })
                addView(uiButton(mark(b) + "اجازه کار در پس‌زمینه (باتری)", style(b)) {
                    try {
                        startActivity(
                            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
                        )
                    } catch (e: Exception) {
                        startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    }
                })
                addView(uiButton(mark(n) + "اجازه اعلان‌ها", style(n)) {
                    if (Build.VERSION.SDK_INT >= 33) {
                        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
                    }
                })
                addView(uiButton(mark(sms) + "اجازه دریافت پیامک کنترلی (برای وقتی پدر خانه نیست)", style(sms)) {
                    requestPermissions(arrayOf(Manifest.permission.RECEIVE_SMS), 2)
                })
            })

            addView(uiCard {
                addView(uiText("📞 شمارهٔ گوشی پدر", 17f, true, top = 0))
                addView(
                    uiText(
                        "فقط پیامک‌هایی که از همین شماره بیایند، قفل/باز را اجرا می‌کنند.",
                        13f, color = Pal.MUTED
                    )
                )
                val phoneEdit = uiInput("مثلاً 09121234567")
                phoneEdit.setText(prefs.parentPhone)
                addView(phoneEdit)
                addView(uiButton("ذخیره شماره") {
                    guarded {
                        prefs.parentPhone = Util.fixDigits(phoneEdit.text.toString()).trim()
                        render()
                    }
                })
            })

            addView(uiButton("درباره سازنده", ST_SOFT) {
                startActivity(Intent(this@ChildActivity, AboutActivity::class.java))
            })
            addView(uiButton("تغییر نقش این گوشی", ST_SOFT) {
                guarded {
                    stopService(Intent(this@ChildActivity, ChildService::class.java))
                    prefs.role = ""
                    prefs.locked = false
                    startActivity(Intent(this@ChildActivity, MainActivity::class.java))
                    finish()
                }
            })
        })
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        render()
    }
}
