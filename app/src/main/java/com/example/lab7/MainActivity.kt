package com.example.lab7

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var switchBatteryMonitor: SwitchCompat
    private lateinit var tvBatteryStatus: TextView

    private var isMonitoringEnabled = false
    private var isAlarmScheduled = false

    companion object {
        private const val LOW_BATTERY_THRESHOLD = 20
        private const val FIFTEEN_MINUTES_MS = 15 * 60 * 1000L
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Leidimo rezultatas */ }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!isMonitoringEnabled) return

            val level = extractBatteryPercentage(intent)
            updateBatteryUI(level)
            evaluateBatteryLevel(level)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        initViews()
        requestNotificationPermissionIfNeeded()
        setupSwitchListener()
    }

    private fun initViews() {
        switchBatteryMonitor = findViewById(R.id.switchBatteryMonitor)
        tvBatteryStatus = findViewById(R.id.tvBatteryStatus)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun setupSwitchListener() {
        switchBatteryMonitor.setOnCheckedChangeListener { _, isChecked ->
            isMonitoringEnabled = isChecked
            if (isChecked) {
                startBatteryMonitoring()
            } else {
                stopBatteryMonitoring()
            }
        }
    }

    private fun startBatteryMonitoring() {
        tvBatteryStatus.text = "Tikrinamas akumuliatoriaus lygis..."
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }

    private fun stopBatteryMonitoring() {
        try {
            unregisterReceiver(batteryReceiver)
        } catch (_: IllegalArgumentException) {
            // Imtuvas jau buvo atregistruotas
        }
        cancelRepeatingLowBatteryAlarm()
        tvBatteryStatus.text = "Sekimas išjungtas"
    }

    private fun extractBatteryPercentage(intent: Intent): Int {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        return if (level >= 0 && scale > 0) (level * 100) / scale else -1
    }

    private fun updateBatteryUI(level: Int) {
        val statusNote = if (level <= LOW_BATTERY_THRESHOLD) " (ŽEMAS LYGIs!)" else " (Normalus)"
        tvBatteryStatus.text = "Akumuliatoriaus lygis: $level%$statusNote"
    }

    private fun evaluateBatteryLevel(level: Int) {
        if (level in 0..LOW_BATTERY_THRESHOLD) {
            if (!isAlarmScheduled) {
                scheduleRepeatingLowBatteryAlarm(level)
            }
        } else {
            cancelRepeatingLowBatteryAlarm()
        }
    }

    private fun scheduleRepeatingLowBatteryAlarm(level: Int) {
        val immediateIntent = Intent(this, BatteryAlarmReceiver::class.java).apply {
            putExtra(BatteryAlarmReceiver.EXTRA_BATTERY_LEVEL, level)
        }
        sendBroadcast(immediateIntent)

        val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = createAlarmPendingIntent(level)

        alarmManager.setInexactRepeating(
            AlarmManager.ELAPSED_REALTIME,
            SystemClock.elapsedRealtime() + FIFTEEN_MINUTES_MS,
            FIFTEEN_MINUTES_MS,
            pendingIntent
        )
        isAlarmScheduled = true
    }

    private fun cancelRepeatingLowBatteryAlarm() {
        val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(createAlarmPendingIntent(-1))
        isAlarmScheduled = false
    }

    private fun createAlarmPendingIntent(level: Int): PendingIntent {
        val intent = Intent(this, BatteryAlarmReceiver::class.java).apply {
            putExtra(BatteryAlarmReceiver.EXTRA_BATTERY_LEVEL, level)
        }
        return PendingIntent.getBroadcast(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isMonitoringEnabled) {
            stopBatteryMonitoring()
        }
    }
}