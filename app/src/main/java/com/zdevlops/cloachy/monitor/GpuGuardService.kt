package com.zdevlops.cloachy.monitor

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import com.zdevlops.cloachy.data.FflagRepository
import com.zdevlops.cloachy.injector.ShizukuRobloxManager
import com.zdevlops.cloachy.model.GpuAlertLevel
import com.zdevlops.cloachy.model.LightingMode
import com.zdevlops.cloachy.model.ShadowDistanceTier
import com.zdevlops.cloachy.model.TextureTier
import kotlinx.coroutines.*

class GpuGuardService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastTriggerTimestamp = 0L

    override fun onCreate() {
        super.onCreate()
        startForeground(
            NotificationHelper.SERVICE_NOTIF_ID,
            NotificationHelper.buildServiceNotification(this, "Memantau GPU saat bermain Roblox...")
        )
        startMonitoringLoop()
    }

    private fun startMonitoringLoop() {
        serviceScope.launch {
            while (isActive) {
                delay(3000L)
                val prefs = getSharedPreferences("cloachy_guard_prefs", Context.MODE_PRIVATE)
                val guardEnabled = prefs.getBoolean("gpu_auto_guard_enabled", true)
                if (!guardEnabled) continue

                val telemetry = SystemTelemetryMonitor.sampleLiveTelemetry(this@GpuGuardService, null)
                if (!telemetry.isRobloxActive) continue

                val now = System.currentTimeMillis()
                if (now - lastTriggerTimestamp < 20_000L) continue

                if (telemetry.gpuAlertLevel == GpuAlertLevel.MAX_100) {
                    lastTriggerTimestamp = now
                    applyAutoDowngrade(
                        isMax100 = true,
                        gpuPercent = telemetry.gpuLoadPercent
                    )
                } else if (telemetry.gpuAlertLevel == GpuAlertLevel.HIGH_80) {
                    lastTriggerTimestamp = now
                    applyAutoDowngrade(
                        isMax100 = false,
                        gpuPercent = telemetry.gpuLoadPercent
                    )
                }
            }
        }
    }

    private fun applyAutoDowngrade(isMax100: Boolean, gpuPercent: Int) {
        var flags = FflagRepository.defaultFlags()
        val summaryText: String

        if (isMax100) {
            flags = FflagRepository.updateFlagInternal(flags, "DFIntDebugFRMQualityLevelOverride", "1")
            flags = FflagRepository.updateFlagInternal(flags, "FFlagFixGraphicsQuality", "True")
            flags = FflagRepository.updateFlagInternal(flags, "FFlagDisablePostFx", "True")
            flags = FflagRepository.applyLighting(flags, LightingMode.VOXEL)
            flags = FflagRepository.applyTexture(flags, TextureTier.LOW)
            flags = FflagRepository.applyShadowDistance(flags, ShadowDistanceTier.LOW)
            summaryText = "GPU mencapai 100%. Grafik otomatis diturunkan ke paling rendah (Lv. 1 · Voxel · Texture Low · Shadow 0%)."
        } else {
            flags = FflagRepository.updateFlagInternal(flags, "DFIntDebugFRMQualityLevelOverride", "10")
            flags = FflagRepository.updateFlagInternal(flags, "FFlagFixGraphicsQuality", "True")
            flags = FflagRepository.applyLighting(flags, LightingMode.SHADOW_MAP)
            flags = FflagRepository.applyTexture(flags, TextureTier.MEDIUM)
            flags = FflagRepository.applyShadowDistance(flags, ShadowDistanceTier.MEDIUM)
            summaryText = "GPU tinggi (${gpuPercent}%). Grafik otomatis diturunkan ke Lv. 10 · ShadowMap · Texture Medium."
        }

        val json = FflagRepository.toPrettyJson(flags)
        ShizukuRobloxManager.writeFflagSilently(this, json)

        getSharedPreferences("cloachy_guard_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("last_auto_downgrade_msg", summaryText)
            .putInt("last_auto_downgrade_level", if (isMax100) 1 else 10)
            .putLong("last_auto_downgrade_ts", System.currentTimeMillis())
            .apply()

        NotificationHelper.sendGpuAutoDowngradeAlert(
            context = this,
            gpuPercent = gpuPercent,
            isMax100 = isMax100,
            actionDetail = summaryText
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
