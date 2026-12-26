package com.stepunlock.guardian

import android.app.*
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.*
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.*
import android.os.*
import android.view.*
import android.widget.*
import java.time.LocalDate

class LockService : Service(), SensorEventListener {
    private val handler = Handler(Looper.getMainLooper())
    private val p by lazy { getSharedPreferences("s", MODE_PRIVATE) }
    private val windows by lazy { getSystemService(WindowManager::class.java) }
    private var overlay: View? = null
    private var label: TextView? = null
    private var current = ""
    private var since = System.currentTimeMillis() - 10_000
    private var lastCount = -1f

    private val tick = object : Runnable {
        override fun run() {
            check()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("lock", "App lock", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "lock").setContentTitle("Step Unlock is on")
            .setSmallIcon(android.R.drawable.ic_lock_lock).build())
        val sensors = getSystemService(SensorManager::class.java)
        val counter = sensors.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        if (counter == null) Toast.makeText(this, "No step sensor on this phone", Toast.LENGTH_LONG).show()
        else sensors.registerListener(this, counter, SensorManager.SENSOR_DELAY_UI)
        handler.post(tick)
    }

    override fun onStartCommand(i: Intent?, flags: Int, id: Int) = START_STICKY

    private fun check() {
        val now = System.currentTimeMillis()
        val events = getSystemService(UsageStatsManager::class.java).queryEvents(since, now)
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) current = e.packageName
        }
        since = now - 1000
        val locked = current in p.getStringSet("apps", emptySet())!!
        val awake = getSystemService(PowerManager::class.java).isInteractive
        val left = p.getInt("left", 0)
        if (!locked || !awake) hide()
        else if (left > 0) { p.edit().putInt("left", left - 1).apply(); hide() }
        else show()
    }

    override fun onSensorChanged(event: SensorEvent) {
        val total = event.values[0]
        val delta = if (lastCount < 0) 0 else (total - lastCount).toInt()
        lastCount = total
        if (p.getInt("left", 0) > 0) return
        val done = p.getInt("done", 0) + delta
        if (done >= p.getInt("goal", 100))
            p.edit().putInt("done", 0).putInt("left", p.getInt("mins", 15) * 60).apply()
        else p.edit().putInt("done", done).apply()
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    private fun show() {
        val message = "Walk to unlock\n\n${p.getInt("done", 0)} / ${p.getInt("goal", 100)} steps"
        if (overlay != null) { label?.text = message; return }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setBackgroundColor(Color.rgb(15, 40, 32)); setPadding(60, 60, 60, 60)
        }
        label = TextView(this).apply { text = message; textSize = 28f; gravity = Gravity.CENTER; setTextColor(Color.WHITE) }
        box.addView(label)
        box.addView(Button(this).apply {
            text = "Go home"
            setOnClickListener {
                startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        })
        box.addView(Button(this).apply {
            text = "Emergency: 2 minutes (3 a day)"
            setOnClickListener {
                val today = LocalDate.now().toString()
                val used = if (p.getString("day", "") == today) p.getInt("used", 0) else 0
                if (used < 3) p.edit().putString("day", today).putInt("used", used + 1).putInt("left", 120).apply()
                else Toast.makeText(context, "No emergency unlocks left today", Toast.LENGTH_SHORT).show()
            }
        })
        windows.addView(box, WindowManager.LayoutParams(-1, -1,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.OPAQUE))
        overlay = box
    }

    private fun hide() {
        overlay?.let { windows.removeView(it) }
        overlay = null
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        getSystemService(SensorManager::class.java).unregisterListener(this)
        hide()
        super.onDestroy()
    }
}
