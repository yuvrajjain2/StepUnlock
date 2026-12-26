package com.stepunlock.guardian

import android.Manifest
import android.app.*
import android.content.*
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.telecom.TelecomManager
import android.text.InputType
import android.widget.*

class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val p = getSharedPreferences("s", MODE_PRIVATE)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 40, 40, 40) }
        fun text(t: String) = box.addView(TextView(this).apply { text = t; textSize = 16f; setPadding(0, 16, 0, 8) })
        fun button(t: String, f: () -> Unit) = box.addView(Button(this).apply { text = t; setOnClickListener { f() } })
        fun number(label: String, key: String, def: Int): EditText {
            text(label)
            return EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER; setText(p.getInt(key, def).toString()); box.addView(this) }
        }

        text("Step Unlock checks which app is open, only to lock the apps you pick, and counts your steps to unlock them. This data stays on your phone.")
        button("1. Allow Usage Access") { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        button("2. Allow Display over apps") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        button("3. Allow Activity and Notifications") {
            val list = mutableListOf(Manifest.permission.ACTIVITY_RECOGNITION)
            if (Build.VERSION.SDK_INT >= 33) list.add(Manifest.permission.POST_NOTIFICATIONS)
            requestPermissions(list.toTypedArray(), 1)
        }
        val steps = number("Steps needed", "goal", 100)
        val mins = number("Minutes unlocked", "mins", 15)

        text("Apps to lock")
        val chosen = p.getStringSet("apps", emptySet())!!.toMutableSet()
        val safe = setOf(packageName, "com.android.settings", "com.google.android.apps.maps",
            "com.google.android.apps.nbu.paisa.user", "com.phonepe.app", "net.one97.paytm",
            getSystemService(TelecomManager::class.java).defaultDialerPackage)
        packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
            .filter { it.first !in safe }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
            .forEach { (pkg, name) ->
                box.addView(CheckBox(this).apply {
                    text = name; isChecked = pkg in chosen
                    setOnCheckedChangeListener { _, on -> if (on) chosen.add(pkg) else chosen.remove(pkg) }
                })
            }

        button("Save and start") {
            val usage = getSystemService(AppOpsManager::class.java).unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED
            val walk = checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == 0
            if (!usage || !walk || !Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Allow all permissions first", Toast.LENGTH_LONG).show()
            } else {
                p.edit().putStringSet("apps", HashSet(chosen))
                    .putInt("goal", (steps.text.toString().toIntOrNull() ?: 100).coerceIn(10, 10000))
                    .putInt("mins", (mins.text.toString().toIntOrNull() ?: 15).coerceIn(1, 180)).apply()
                startForegroundService(Intent(this, LockService::class.java))
                Toast.makeText(this, "Locking is on", Toast.LENGTH_SHORT).show()
            }
        }
        button("Stop locking") { stopService(Intent(this, LockService::class.java)) }
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(box) })
    }
}
