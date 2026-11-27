package com.zdevlops.cloachy.model

enum class MainTab(val index: Int, val label: String) {
    MONITOR(0, "Monitor"),
    VISUAL(1, "Visual"),
    FFLAG(2, "FFlag"),
    PROFIL(3, "Profil")
}

enum class NavGlassStyle {
    SPOTLIGHT,
    BUBBLE
}

enum class LightingMode(val label: String, val subtitle: String) {
    VOXEL("Voxel", "Ringan / FPS"),
    SHADOW_MAP("ShadowMap", "Seimbang"),
    FUTURE("Future Is Bright", "Visual HD")
}

enum class TextureTier(val label: String, val flagVal: String) {
    LOW("Low", "0"),
    MEDIUM("Medium", "1"),
    HIGH("High", "2"),
    ULTRA("Ultra", "3")
}

enum class ShadowDistanceTier(val label: String, val displayVal: String, val flagVal: String) {
    LOW("Dekat (Off)", "Dekat (0%)", "0"),
    MEDIUM("Menengah", "Menengah (50%)", "50"),
    ULTRA("Maksimal", "Ultra (100%)", "100")
}

enum class InjectorEngineMode(val label: String, val subtitle: String) {
    HYBRID("Hybrid Auto", "Shizuku Fast + APK Patch Fallback"),
    SHIZUKU_FAST("Shizuku Direct", "Inject JSON langsung tanpa bongkar APK"),
    APK_PATCHER("Built-in Patcher", "Suntik aset APK + Re-sign Keystore tetap")
}

enum class UpdatePolicyMode(val label: String, val subtitle: String) {
    SKIP_UPDATE("Abaikan Update", "Langsung inject & masuk tanpa uninstall"),
    AUTO_UPDATE("Auto-Update", "Cek versi & otomatis inject ulang")
}

enum class GpuAlertLevel {
    NONE,
    HIGH_80,
    MAX_100
}

enum class AppUpdateStage {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    DOWNLOADING,
    READY_TO_INSTALL,
    ERROR
}

data class AppUpdateInfo(
    val currentVersion: String = "1.0.0",
    val latestVersion: String = "1.0.0",
    val releaseNotes: String = "CLOACHY v1.0.0 Release stabil.",
    val downloadUrl: String = "",
    val publishedAt: String = "",
    val stage: AppUpdateStage = AppUpdateStage.IDLE,
    val downloadProgress: Int = 0,
    val statusMessage: String = "Versi v1.0.0 (Release) terpasang"
)

data class DeviceSpecs(
    val modelName: String = "Memindai perangkat...",
    val socInfo: String = "Membaca Chipset & Vulkan API...",
    val chipShort: String = "-",
    val tierBadge: String = "Scanning...",
    val cpuCores: Int = 8,
    val ramGb: Int = 8,
    val refreshRateHz: Int = 120,
    val batteryTempC: Float = 36.4f,
    val isScanning: Boolean = true
)

data class EnvironmentStatus(
    val isRobloxInstalled: Boolean = false,
    val robloxVersionName: String = "Tidak terpasang",
    val isUsbDebuggingEnabled: Boolean = false,
    val isWirelessDebuggingEnabled: Boolean = false,
    val isShizukuInstalled: Boolean = false,
    val isShizukuRunning: Boolean = false,
    val isShizukuGranted: Boolean = false
)

data class TelemetryState(
    val cpuLoadPercent: Int = 12,
    val gpuLoadPercent: Int = 8,
    val gpuSensorSource: String = "Hardware Idle",
    val fps: Int = 60,
    val frameTimeMs: Float = 16.6f,
    val tempC: Float = 35.2f,
    val ramUsedGb: Float = 4.2f,
    val ramTotalGb: Float = 8.0f,
    val isRobloxActive: Boolean = false,
    val sessionStatusTitle: String = "Standby · Tidak ada sesi Roblox aktif",
    val gpuAlertLevel: GpuAlertLevel = GpuAlertLevel.NONE,
    val autoActionSummary: String? = null
)

data class FflagItem(
    val key: String,
    val value: String,
    val defaultValue: String,
    val isLockedBuiltIn: Boolean = true,
    val maxLimit: Int? = null,
    val minLimit: Int? = null,
    val description: String
)

data class LaunchResult(
    val success: Boolean,
    val methodUsed: String,
    val message: String
)

data class SessionRecord(
    val gameName: String,
    val peakLoad: String,
    val resultSummary: String,
    val timestampLabel: String
)
