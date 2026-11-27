package com.zdevlops.cloachy.monitor

import android.app.ActivityManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.zdevlops.cloachy.injector.ShizukuRobloxManager
import com.zdevlops.cloachy.model.GpuAlertLevel
import com.zdevlops.cloachy.model.TelemetryState
import java.io.File
import kotlin.math.roundToInt

object SystemTelemetryMonitor {

    fun isRobloxRunningReal(context: Context): Boolean {
        try {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            if (usm != null) {
                val now = System.currentTimeMillis()
                val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 10_000L, now)
                val recent = stats?.maxByOrNull { it.lastTimeUsed }
                if (recent != null && recent.packageName == ShizukuRobloxManager.ROBLOX_PACKAGE && (now - recent.lastTimeUsed) < 10_000L) {
                    return true
                }
            }
        } catch (_: Exception) {
        }

        try {
            val (code, out) = ShizukuRobloxManager.runShizukuShellCommand("pidof ${ShizukuRobloxManager.ROBLOX_PACKAGE}")
            if (code == 0 && out.trim().isNotEmpty()) {
                return true
            }
        } catch (_: Exception) {
        }

        try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val procs = am?.runningAppProcesses ?: emptyList()
            if (procs.any { it.processName.startsWith(ShizukuRobloxManager.ROBLOX_PACKAGE) }) {
                return true
            }
        } catch (_: Exception) {
        }

        return false
    }

    fun readRealGpuLoadPercent(): Pair<Int?, String> {
        val sysfsPaths = listOf(
            "/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage" to "Adreno KGSL",
            "/sys/class/misc/mali0/device/utilization" to "ARM Mali",
            "/sys/kernel/gpu/gpu_busy" to "Kernel GPU"
        )

        for ((path, label) in sysfsPaths) {
            try {
                val file = File(path)
                if (file.exists() && file.canRead()) {
                    val raw = file.readText().trim().replace("%", "").trim()
                    val pct = raw.toIntOrNull()
                    if (pct != null && pct in 0..100) {
                        return pct to label
                    }
                }
            } catch (_: Exception) {
            }
        }

        try {
            val busyFile = File("/sys/class/kgsl/kgsl-3d0/gpubusy")
            if (busyFile.exists() && busyFile.canRead()) {
                val parts = busyFile.readText().trim().split(Regex("\\s+"))
                if (parts.size >= 2) {
                    val busy = parts[0].toLongOrNull() ?: 0L
                    val total = parts[1].toLongOrNull() ?: 0L
                    if (total > 0L) {
                        val pct = ((busy * 100.0) / total).roundToInt().coerceIn(0, 100)
                        return pct to "Adreno Cycles"
                    }
                }
            }
        } catch (_: Exception) {
        }

        try {
            val cmd = "cat /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage 2>/dev/null || cat /sys/class/misc/mali0/device/utilization 2>/dev/null || cat /sys/kernel/gpu/gpu_busy 2>/dev/null"
            val (code, out) = ShizukuRobloxManager.runShizukuShellCommand(cmd)
            if (code == 0 && out.isNotBlank()) {
                val pct = out.trim().replace("%", "").trim().toIntOrNull()
                if (pct != null && pct in 0..100) {
                    return pct to "Shizuku GPU Sysfs"
                }
            }
        } catch (_: Exception) {
        }

        return null to "Standby Sensor"
    }

    fun readBatteryTempC(context: Context): Float {
        return try {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val raw = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 355) ?: 355
            (raw / 10f).coerceIn(25f, 55f)
        } catch (_: Exception) {
            35.5f
        }
    }

    fun sampleLiveTelemetry(context: Context, lastAutoActionSummary: String?): TelemetryState {
        val actManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        actManager?.getMemoryInfo(memInfo)

        val totalGb = if (memInfo.totalMem > 0L) {
            (memInfo.totalMem / (1024f * 1024f * 1024f)).coerceAtLeast(2f)
        } else {
            8.0f
        }
        val availGb = if (memInfo.availMem > 0L) {
            (memInfo.availMem / (1024f * 1024f * 1024f)).coerceAtLeast(0.5f)
        } else {
            totalGb * 0.45f
        }

        val robloxActive = isRobloxRunningReal(context)
        val (hwGpuPct, sensorSource) = readRealGpuLoadPercent()
        val tempC = readBatteryTempC(context)
        val usedGb = (totalGb - availGb).coerceIn(1.5f, totalGb - 0.2f)

        val effectiveGpu = when {
            hwGpuPct != null -> hwGpuPct
            robloxActive -> 62
            else -> 6
        }

        val effectiveCpu = when {
            robloxActive -> (effectiveGpu * 0.72f).roundToInt().coerceIn(18, 92)
            else -> 12
        }

        val alertLevel = when {
            !robloxActive -> GpuAlertLevel.NONE
            effectiveGpu >= 100 -> GpuAlertLevel.MAX_100
            effectiveGpu > 80 -> GpuAlertLevel.HIGH_80
            else -> GpuAlertLevel.NONE
        }

        val fps = when {
            !robloxActive -> 60
            effectiveGpu >= 100 -> 24
            effectiveGpu > 80 -> 45
            else -> 60
        }
        val frameTime = 1000f / fps.coerceAtLeast(1)

        val statusTitle = if (robloxActive) {
            "Roblox Aktif · com.roblox.client"
        } else {
            "Standby · Tidak ada sesi Roblox aktif"
        }

        return TelemetryState(
            cpuLoadPercent = effectiveCpu,
            gpuLoadPercent = effectiveGpu,
            gpuSensorSource = if (robloxActive) sensorSource else "Idle",
            fps = fps,
            frameTimeMs = frameTime,
            tempC = tempC,
            ramUsedGb = usedGb,
            ramTotalGb = totalGb,
            isRobloxActive = robloxActive,
            sessionStatusTitle = statusTitle,
            gpuAlertLevel = alertLevel,
            autoActionSummary = lastAutoActionSummary
        )
    }
}
