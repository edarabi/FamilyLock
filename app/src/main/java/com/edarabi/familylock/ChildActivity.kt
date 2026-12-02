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

    private fun mark(ok: Boolean) = if (ok) "✅ " else "⚠️ "

    /** وقتی گوشی پدر قبلاً وصل شده، تغییرات حساس فقط با کد جفت‌سازی ممکن است */
    private fun guarded(action: () -> Unit) {
        if (!prefs.paired) {
            action()
            return
        }
        val et = EditText(this)
        et.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        AlertDialog.Builder(this)
            .setTitle("کد جفت‌سازی را وارد کن")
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
        setContentView(screen {
            addView(uiText("گوشی فرزند", 26f, true))
            addView(uiText("این گوشی از طریق گوشی پدر (روی همین وای‌فای) کنترل می‌شود. اعلان «قفل‌یار فعال است» همیشه نمایش داده می‌شود.", 15f))
            addView(uiText("آدرس این گوشی در شبکه:", 15f))
            addView(uiText(if (ip.isEmpty()) "به وای‌فای وصل نیست" else ip, 28f, true, center = true, ltr = true))

            if (prefs.paired) {
                addView(uiText("✅ گوشی پدر جفت شده است. کد برای امنیت پنهان شد.", 16f, true))
            } else {
                addView(uiText("کد جفت‌سازی (این کد را در گوشی پدر وارد کن):", 15f))
                addView(uiText(prefs.code, 36f, true, center = true, ltr = true))
            }
            addView(uiButton("ساخت کد جدید") {
                guarded {
                    prefs.code = Util.newCode()
                    render()
                }
            })

            addView(uiText("مجوزهای لازم (همه باید ✅ باشند):", 17f, true))
            addView(uiButton(mark(adminOk()) + "مجوز قفل صفحه (مدیر دستگاه)") {
                if (adminOk()) {
                    Toast.makeText(this@ChildActivity, "فعال است", Toast.LENGTH_SHORT).show()
                } else {
                    val i = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                    i.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminName())
                    i.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "برای اینکه پدر بتواند صفحه را قفل کند")
                    startActivity(i)
                }
            })
            addView(uiButton(mark(overlayOk()) + "نمایش روی سایر برنامه‌ها (برای پیام قفل)") {
                try {
                    startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                    )
                } catch (e: Exception) {
                    startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            })
            addView(uiButton(mark(batteryOk()) + "اجازه کار در پس‌زمینه (باتری)") {
                try {
                    startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
                    )
                } catch (e: Exception) {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            })
            addView(uiButton(mark(notifOk()) + "اجازه اعلان‌ها") {
                if (Build.VERSION.SDK_INT >= 33) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
                }
            })

            addView(uiButton("تغییر نقش این گوشی") {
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
