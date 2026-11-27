package com.zdevlops.cloachy

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.zdevlops.cloachy.data.DeviceScanner
import com.zdevlops.cloachy.data.FflagRepository
import com.zdevlops.cloachy.injector.ShizukuRobloxManager
import com.zdevlops.cloachy.model.*
import com.zdevlops.cloachy.monitor.GpuGuardService
import com.zdevlops.cloachy.monitor.NotificationHelper
import com.zdevlops.cloachy.monitor.SystemTelemetryMonitor
import com.zdevlops.cloachy.ui.components.GlassyNavBar
import com.zdevlops.cloachy.ui.screens.FflagScreen
import com.zdevlops.cloachy.ui.screens.MonitorScreen
import com.zdevlops.cloachy.ui.screens.ProfilScreen
import com.zdevlops.cloachy.ui.screens.VisualScreen
import com.zdevlops.cloachy.ui.theme.*
import com.zdevlops.cloachy.updater.AppUpdateManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    private var requestedTabState = mutableStateOf<MainTab?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NotificationHelper.ensureChannels(this)
        handleTabIntent(intent)
        setContent {
            CloachyTheme {
                CloachyApp(
                    externalTabRequest = requestedTabState.value,
                    onConsumeExternalTab = { requestedTabState.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleTabIntent(intent)
    }

    private fun handleTabIntent(intent: Intent?) {
        val target = intent?.getStringExtra(NotificationHelper.EXTRA_OPEN_TAB)
        if (target == "PROFIL") {
            requestedTabState.value = MainTab.PROFIL
        }
    }
}

@Composable
fun CloachyApp(
    externalTabRequest: MainTab? = null,
    onConsumeExternalTab: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val prefs = remember { context.getSharedPreferences("cloachy_guard_prefs", Context.MODE_PRIVATE) }

    var selectedTab by remember { mutableStateOf(MainTab.MONITOR) }
    var navStyle by remember { mutableStateOf(NavGlassStyle.SPOTLIGHT) }

    LaunchedEffect(externalTabRequest) {
        if (externalTabRequest != null) {
            selectedTab = externalTabRequest
            onConsumeExternalTab()
        }
    }

    val deviceSpecs by remember { mutableStateOf(DeviceScanner.scanDevice(context)) }
    var envStatus by remember { mutableStateOf(ShizukuRobloxManager.checkEnvironment(context)) }
    var engineMode by remember { mutableStateOf(InjectorEngineMode.HYBRID) }
    var updatePolicy by remember { mutableStateOf(UpdatePolicyMode.SKIP_UPDATE) }

    // App Self-Updater States
    val currentAppVersion = remember { AppUpdateManager.getCurrentVersion() }
    var autoCheckAppUpdate by remember { mutableStateOf(AppUpdateManager.isAutoCheckEnabled(context)) }
    var repoSlug by remember { mutableStateOf(AppUpdateManager.getRepoSlug(context)) }
    var appUpdateInfo by remember {
        mutableStateOf(
            AppUpdateInfo(
                currentVersion = currentAppVersion,
                latestVersion = currentAppVersion
            )
        )
    }

    var gpuAutoGuardEnabled by remember {
        mutableStateOf(prefs.getBoolean("gpu_auto_guard_enabled", true))
    }
    var lastAutoSummary by remember {
        mutableStateOf(prefs.getString("last_auto_downgrade_msg", null))
    }
    var lastHandledServiceTs by remember {
        mutableLongStateOf(prefs.getLong("last_auto_downgrade_ts", 0L))
    }
    var pollTick by remember { mutableIntStateOf(0) }

    var activePreset by remember { mutableStateOf("Standar") }
    var graphicsLevel by remember { mutableIntStateOf(5) }
    var strictAppLock by remember { mutableStateOf(true) }
    var lightingMode by remember { mutableStateOf(LightingMode.SHADOW_MAP) }
    var textureTier by remember { mutableStateOf(TextureTier.MEDIUM) }
    var shadowDistanceTier by remember { mutableStateOf(ShadowDistanceTier.MEDIUM) }

    var fflags by remember { mutableStateOf(FflagRepository.defaultFlags(deviceSpecs.refreshRateHz)) }
    var backupFlags by remember { mutableStateOf<List<FflagItem>?>(null) }
    var sessionHistory by remember { mutableStateOf<List<SessionRecord>>(emptyList()) }

    fun showMessage(msg: String) {
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    // Auto-check CLOACHY update saat aplikasi dibuka jika fitur aktif
    LaunchedEffect(Unit) {
        if (autoCheckAppUpdate) {
            appUpdateInfo = appUpdateInfo.copy(
                stage = AppUpdateStage.CHECKING,
                statusMessage = "Memeriksa pembaruan CLOACHY..."
            )
            val result = AppUpdateManager.checkForUpdates(
                context = context,
                repoSlug = repoSlug,
                notifyIfAvailable = true
            )
            appUpdateInfo = result
        }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            showMessage("Izinkan notifikasi agar info update & peringatan GPU muncul")
        }
    }

    fun startGuardServiceIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasPerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasPerm) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        try {
            val intent = Intent(context, GpuGuardService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        } catch (_: Exception) {
        }
    }

    LaunchedEffect(gpuAutoGuardEnabled) {
        prefs.edit().putBoolean("gpu_auto_guard_enabled", gpuAutoGuardEnabled).apply()
        if (gpuAutoGuardEnabled) {
            startGuardServiceIfNeeded()
        } else {
            try {
                context.stopService(Intent(context, GpuGuardService::class.java))
            } catch (_: Exception) {
            }
        }
    }

    DisposableEffect(Unit) {
        val permListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == ShizukuRobloxManager.SHIZUKU_REQ_CODE) {
                envStatus = ShizukuRobloxManager.checkEnvironment(context)
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    showMessage("Izin Shizuku berhasil diberikan!")
                } else {
                    showMessage("Izin Shizuku ditolak")
                }
            }
        }
        val binderListener = Shizuku.OnBinderReceivedListener {
            envStatus = ShizukuRobloxManager.checkEnvironment(context)
        }
        try {
            Shizuku.addRequestPermissionResultListener(permListener)
            Shizuku.addBinderReceivedListenerSticky(binderListener)
        } catch (_: Exception) {
        }
        onDispose {
            try {
                Shizuku.removeRequestPermissionResultListener(permListener)
                Shizuku.removeBinderReceivedListener(binderListener)
            } catch (_: Exception) {
            }
        }
    }

    fun applyPreset(presetName: String, silent: Boolean = false) {
        activePreset = presetName
        when (presetName) {
            "Anti-Lag" -> {
                graphicsLevel = 1
                lightingMode = LightingMode.VOXEL
                textureTier = TextureTier.LOW
                shadowDistanceTier = ShadowDistanceTier.LOW
                strictAppLock = true
                var updated = FflagRepository.updateFlagInternal(fflags, "DFIntDebugFRMQualityLevelOverride", "1")
                updated = FflagRepository.updateFlagInternal(updated, "FFlagFixGraphicsQuality", "True")
                updated = FflagRepository.updateFlagInternal(updated, "FFlagDisablePostFx", "True")
                updated = FflagRepository.applyLighting(updated, LightingMode.VOXEL)
                updated = FflagRepository.applyTexture(updated, TextureTier.LOW)
                updated = FflagRepository.applyShadowDistance(updated, ShadowDistanceTier.LOW)
                fflags = updated
            }
            "Mentok Lv. 21" -> {
                graphicsLevel = 21
                lightingMode = LightingMode.FUTURE
                textureTier = TextureTier.ULTRA
                shadowDistanceTier = ShadowDistanceTier.ULTRA
                strictAppLock = true
                var updated = FflagRepository.updateFlagInternal(fflags, "DFIntDebugFRMQualityLevelOverride", "21")
                updated = FflagRepository.updateFlagInternal(updated, "FFlagFixGraphicsQuality", "True")
                updated = FflagRepository.updateFlagInternal(updated, "FFlagDisablePostFx", "False")
                updated = FflagRepository.applyLighting(updated, LightingMode.FUTURE)
                updated = FflagRepository.applyTexture(updated, TextureTier.ULTRA)
                updated = FflagRepository.applyShadowDistance(updated, ShadowDistanceTier.ULTRA)
                fflags = updated
            }
            else -> {
                graphicsLevel = 5
                lightingMode = LightingMode.SHADOW_MAP
                textureTier = TextureTier.MEDIUM
                shadowDistanceTier = ShadowDistanceTier.MEDIUM
                strictAppLock = true
                var updated = FflagRepository.updateFlagInternal(fflags, "DFIntDebugFRMQualityLevelOverride", "5")
                updated = FflagRepository.updateFlagInternal(updated, "FFlagFixGraphicsQuality", "True")
                updated = FflagRepository.updateFlagInternal(updated, "FFlagDisablePostFx", "False")
                updated = FflagRepository.applyLighting(updated, LightingMode.SHADOW_MAP)
                updated = FflagRepository.applyTexture(updated, TextureTier.MEDIUM)
                updated = FflagRepository.applyShadowDistance(updated, ShadowDistanceTier.MEDIUM)
                fflags = updated
            }
        }
        if (!silent) showMessage("Preset $presetName diterapkan")
    }

    val telemetry = remember(pollTick, lastAutoSummary) {
        SystemTelemetryMonitor.sampleLiveTelemetry(context, lastAutoSummary)
    }

    LaunchedEffect(gpuAutoGuardEnabled) {
        while (true) {
            delay(3500L)
            pollTick++
            envStatus = ShizukuRobloxManager.checkEnvironment(context)

            val serviceTs = prefs.getLong("last_auto_downgrade_ts", 0L)
            if (serviceTs > lastHandledServiceTs) {
                lastHandledServiceTs = serviceTs
                val msg = prefs.getString("last_auto_downgrade_msg", null)
                val lvl = prefs.getInt("last_auto_downgrade_level", 1)
                lastAutoSummary = msg
                if (lvl == 1) {
                    applyPreset("Anti-Lag", silent = true)
                    activePreset = "Auto Lv. 1 (GPU 100%)"
                } else {
                    graphicsLevel = 10
                    lightingMode = LightingMode.SHADOW_MAP
                    textureTier = TextureTier.MEDIUM
                    shadowDistanceTier = ShadowDistanceTier.MEDIUM
                    var updated = FflagRepository.updateFlagInternal(fflags, "DFIntDebugFRMQualityLevelOverride", "10")
                    updated = FflagRepository.applyLighting(updated, LightingMode.SHADOW_MAP)
                    updated = FflagRepository.applyTexture(updated, TextureTier.MEDIUM)
                    updated = FflagRepository.applyShadowDistance(updated, ShadowDistanceTier.MEDIUM)
                    fflags = updated
                    activePreset = "Auto Lv. 10 (GPU >80%)"
                }
                val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                sessionHistory = listOf(
                    SessionRecord(
                        gameName = "Auto GPU Guard Trigger",
                        peakLoad = if (lvl == 1) "GPU 100% Render" else "GPU > 80% Render",
                        resultSummary = if (lvl == 1) "Turun Otomatis ke Lv. 1" else "Turun Otomatis ke Lv. 10",
                        timestampLabel = timeStr
                    )
                ) + sessionHistory.take(9)
            }
        }
    }

    val jsonOutput = remember(fflags) { FflagRepository.toPrettyJson(fflags) }
    val hasAppUpdateBadge = appUpdateInfo.stage == AppUpdateStage.UPDATE_AVAILABLE ||
            appUpdateInfo.stage == AppUpdateStage.READY_TO_INSTALL

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(RoomWarmTop, RoomWarmMid, RoomWarmLow, RoomWarmDeep)
                )
            )
            .background(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x667DD3FC), Color.Transparent),
                    center = Offset(750f, 180f),
                    radius = 650f
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .frostedGlassCard(18)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    androidx.compose.foundation.Image(
                        painter = androidx.compose.ui.res.painterResource(id = R.drawable.ic_cloachy_logo),
                        contentDescription = "Logo CLOACHY",
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
                    )
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("CLOACHY", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.White.copy(alpha = 0.16f))
                                    .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text("v$currentAppVersion", fontFamily = FontFamily.Monospace, fontSize = 9.sp, color = AmberGlow)
                            }
                        }
                        Text("BY @Zdevlops · Release Edition", fontSize = 10.sp, color = Taupe200.copy(alpha = 0.85f))
                    }
                }

                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.25f))
                        .border(1.dp, Color.White.copy(alpha = 0.15f), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (telemetry.isRobloxActive) Color(0xFF6EE7B7) else AmberGlow)
                    )
                    Text(
                        text = if (telemetry.isRobloxActive) "In-Game" else "Standby",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = Taupe100
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp)
                    .padding(top = 4.dp, bottom = 108.dp)
            ) {
                when (selectedTab) {
                    MainTab.MONITOR -> MonitorScreen(
                        deviceSpecs = deviceSpecs,
                        envStatus = envStatus,
                        telemetry = telemetry,
                        activeProfileLabel = activePreset,
                        currentGraphicsLevel = graphicsLevel,
                        engineMode = engineMode,
                        updatePolicy = updatePolicy,
                        gpuAutoGuardEnabled = gpuAutoGuardEnabled,
                        onToggleGpuAutoGuard = { enabled ->
                            gpuAutoGuardEnabled = enabled
                            showMessage(if (enabled) "Auto-Notifikasi & Turun Grafik GPU Aktif" else "GPU Auto-Guard Dimatikan")
                        },
                        onLaunchRoblox = {
                            if (gpuAutoGuardEnabled) startGuardServiceIfNeeded()
                            val res = ShizukuRobloxManager.injectAndLaunchRoblox(
                                context = context,
                                jsonContent = jsonOutput,
                                engineMode = engineMode,
                                updatePolicy = updatePolicy
                            )
                            val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                            sessionHistory = listOf(
                                SessionRecord(
                                    gameName = "Roblox Launch (${res.methodUsed})",
                                    peakLoad = "Grafik Lv. $graphicsLevel · ${lightingMode.label}",
                                    resultSummary = if (res.success) "Inject & Launch Sukses" else "Gagal Launch",
                                    timestampLabel = timeStr
                                )
                            ) + sessionHistory.take(9)
                            showMessage(res.message)
                        },
                        onRefreshDetection = {
                            pollTick++
                            envStatus = ShizukuRobloxManager.checkEnvironment(context)
                            val activeNow = SystemTelemetryMonitor.isRobloxRunningReal(context)
                            showMessage(if (activeNow) "Roblox aktif terdeteksi (GPU ${telemetry.gpuLoadPercent}%)" else "Standby · Tidak ada game berjalan")
                        }
                    )

                    MainTab.VISUAL -> VisualScreen(
                        graphicsLevel = graphicsLevel,
                        strictAppLock = strictAppLock,
                        lightingMode = lightingMode,
                        textureTier = textureTier,
                        shadowDistanceTier = shadowDistanceTier,
                        onGraphicsLevelChange = { lvl ->
                            val clamped = lvl.coerceIn(1, 21)
                            graphicsLevel = clamped
                            fflags = FflagRepository.updateFlagInternal(fflags, "DFIntDebugFRMQualityLevelOverride", clamped.toString())
                        },
                        onStrictAppLockChange = { locked ->
                            strictAppLock = locked
                            fflags = FflagRepository.updateFlagInternal(fflags, "FFlagFixGraphicsQuality", if (locked) "True" else "False")
                            showMessage(if (locked) "Setting grafik dikunci: menu in-game tidak berpengaruh" else "Kunci in-game dilepas")
                        },
                        onLightingModeChange = { mode ->
                            lightingMode = mode
                            fflags = FflagRepository.applyLighting(fflags, mode)
                        },
                        onTextureTierChange = { tier ->
                            textureTier = tier
                            fflags = FflagRepository.applyTexture(fflags, tier)
                        },
                        onShadowDistanceChange = { dist ->
                            shadowDistanceTier = dist
                            fflags = FflagRepository.applyShadowDistance(fflags, dist)
                        }
                    )

                    MainTab.FFLAG -> FflagScreen(
                        activePreset = activePreset,
                        fflags = fflags,
                        jsonOutput = jsonOutput,
                        onApplyPreset = { applyPreset(it) },
                        onAddManualFlag = { k, v ->
                            val (updated, msg) = FflagRepository.addOrUpdateManualFlag(fflags, k, v)
                            fflags = updated
                            showMessage(msg)
                        },
                        onEditManualFlag = { k, v ->
                            val (updated, _) = FflagRepository.addOrUpdateManualFlag(fflags, k, v)
                            fflags = updated
                        },
                        onDeleteManualFlag = { k ->
                            fflags = FflagRepository.removeManualFlag(fflags, k)
                            showMessage("Manual FFlag \"$k\" dihapus")
                        },
                        onBackup = {
                            backupFlags = fflags
                            showMessage("Backup konfigurasi berhasil disimpan")
                        },
                        onRestore = {
                            val saved = backupFlags
                            if (saved != null) {
                                fflags = saved
                                showMessage("Konfigurasi dipulihkan dari backup")
                            } else {
                                showMessage("Belum ada cadangan tersimpan")
                            }
                        },
                        onCopyJson = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("ClientAppSettings.json", jsonOutput))
                            val file = FflagRepository.exportClientAppSettings(context, jsonOutput)
                            showMessage("Disalin & diekspor ke ${file.name}")
                        }
                    )

                    MainTab.PROFIL -> ProfilScreen(
                        envStatus = envStatus,
                        engineMode = engineMode,
                        updatePolicy = updatePolicy,
                        navStyle = navStyle,
                        sessionHistory = sessionHistory,
                        appUpdateInfo = appUpdateInfo,
                        autoCheckAppUpdate = autoCheckAppUpdate,
                        repoSlug = repoSlug,
                        onToggleAutoCheckAppUpdate = { enabled ->
                            autoCheckAppUpdate = enabled
                            AppUpdateManager.setAutoCheckEnabled(context, enabled)
                            showMessage(if (enabled) "Auto-cek update CLOACHY aktif" else "Auto-cek update dimatikan")
                        },
                        onRepoSlugChange = { newRepo ->
                            repoSlug = newRepo.trim().ifEmpty { AppUpdateManager.DEFAULT_GITHUB_REPO }
                            AppUpdateManager.setRepoSlug(context, repoSlug)
                            showMessage("Source repo disimpan: $repoSlug")
                        },
                        onCheckAppUpdateNow = {
                            scope.launch {
                                appUpdateInfo = appUpdateInfo.copy(
                                    stage = AppUpdateStage.CHECKING,
                                    statusMessage = "Memeriksa rilis terbaru di $repoSlug..."
                                )
                                val res = AppUpdateManager.checkForUpdates(
                                    context = context,
                                    repoSlug = repoSlug,
                                    notifyIfAvailable = true
                                )
                                appUpdateInfo = res
                                showMessage(res.statusMessage)
                            }
                        },
                        onInstallAppUpdateNow = {
                            scope.launch {
                                appUpdateInfo = appUpdateInfo.copy(
                                    stage = AppUpdateStage.DOWNLOADING,
                                    downloadProgress = 1,
                                    statusMessage = "Mengunduh CLOACHY v${appUpdateInfo.latestVersion}..."
                                )
                                val (ok, msg) = AppUpdateManager.downloadAndInstallUpdate(
                                    context = context,
                                    updateInfo = appUpdateInfo,
                                    onProgress = { pct ->
                                        appUpdateInfo = appUpdateInfo.copy(
                                            stage = AppUpdateStage.DOWNLOADING,
                                            downloadProgress = pct
                                        )
                                    }
                                )
                                appUpdateInfo = appUpdateInfo.copy(
                                    stage = if (ok) AppUpdateStage.READY_TO_INSTALL else AppUpdateStage.UPDATE_AVAILABLE,
                                    statusMessage = msg
                                )
                                showMessage(msg)
                            }
                        },
                        onOpenDeveloperOptions = {
                            if (!ShizukuRobloxManager.openDeveloperOptions(context)) {
                                showMessage("Buka Pengaturan -> Opsi Developer secara manual")
                            }
                        },
                        onRequestShizukuPermission = {
                            if (!ShizukuRobloxManager.requestShizukuPermission()) {
                                showMessage("Pastikan service Shizuku sudah berjalan dulu")
                            }
                        },
                        onOpenShizukuApp = {
                            if (!ShizukuRobloxManager.openShizukuApp(context)) {
                                showMessage("Aplikasi Shizuku belum terpasang di perangkat ini")
                            }
                        },
                        onRefreshStatus = {
                            envStatus = ShizukuRobloxManager.checkEnvironment(context)
                            showMessage("Status USB Debugging & Shizuku diperbarui")
                        },
                        onEngineModeChange = {
                            engineMode = it
                            showMessage("Engine: ${it.label}")
                        },
                        onUpdatePolicyChange = {
                            updatePolicy = it
                            showMessage("Kebijakan Update: ${it.label}")
                        },
                        onNavStyleChange = {
                            navStyle = it
                            showMessage("Gaya navigasi: ${if (it == NavGlassStyle.SPOTLIGHT) "Spotlight Beam" else "Bubble Notch"}")
                        }
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            GlassyNavBar(
                selectedTab = selectedTab,
                navStyle = navStyle,
                hasAppUpdateBadge = hasAppUpdateBadge,
                onSelectTab = { selectedTab = it }
            )
        }
    }
}
