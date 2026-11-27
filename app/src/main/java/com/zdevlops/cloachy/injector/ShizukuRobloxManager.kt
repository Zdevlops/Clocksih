package com.zdevlops.cloachy.injector

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.Base64
import com.zdevlops.cloachy.data.FflagRepository
import com.zdevlops.cloachy.model.EnvironmentStatus
import com.zdevlops.cloachy.model.InjectorEngineMode
import com.zdevlops.cloachy.model.LaunchResult
import com.zdevlops.cloachy.model.UpdatePolicyMode
import rikka.shizuku.Shizuku
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

object ShizukuRobloxManager {

    const val ROBLOX_PACKAGE = "com.roblox.client"
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    const val SHIZUKU_REQ_CODE = 1042

    fun checkEnvironment(context: Context): EnvironmentStatus {
        val pm = context.packageManager

        var robloxInstalled = false
        var robloxVersion = "Tidak terpasang"
        try {
            @Suppress("DEPRECATION")
            val pkgInfo = pm.getPackageInfo(ROBLOX_PACKAGE, 0)
            robloxInstalled = true
            robloxVersion = "v${pkgInfo.versionName ?: "Terpasang"}"
        } catch (_: Exception) {
        }

        var shizukuInstalled = false
        try {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(SHIZUKU_PACKAGE, 0)
            shizukuInstalled = true
        } catch (_: Exception) {
        }

        val usbDebug = try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        } catch (_: Exception) {
            false
        }

        val wirelessDebug = try {
            Settings.Global.getInt(context.contentResolver, "adb_wifi_enabled", 0) == 1
        } catch (_: Exception) {
            false
        }

        val shizukuRunning = try {
            Shizuku.pingBinder()
        } catch (_: Exception) {
            false
        }

        val shizukuGranted = if (shizukuRunning) {
            try {
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            } catch (_: Exception) {
                false
            }
        } else {
            false
        }

        return EnvironmentStatus(
            isRobloxInstalled = robloxInstalled,
            robloxVersionName = robloxVersion,
            isUsbDebuggingEnabled = usbDebug,
            isWirelessDebuggingEnabled = wirelessDebug,
            isShizukuInstalled = shizukuInstalled,
            isShizukuRunning = shizukuRunning,
            isShizukuGranted = shizukuGranted
        )
    }

    fun openDeveloperOptions(context: Context): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            try {
                val fallback = Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    fun openShizukuApp(context: Context): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
        return if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            true
        } else {
            false
        }
    }

    fun requestShizukuPermission(): Boolean {
        return try {
            if (Shizuku.pingBinder()) {
                Shizuku.requestPermission(SHIZUKU_REQ_CODE)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun runShizukuShellCommand(command: String): Pair<Int, String> {
        return try {
            if (!Shizuku.pingBinder() || Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                return -1 to "Shizuku belum aktif atau izin belum diberikan"
            }
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            )
            method.isAccessible = true
            val process = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
            val output = process.inputStream.bufferedReader().readText()
            val error = process.errorStream.bufferedReader().readText()
            val exitCode = process.waitFor()
            exitCode to (output.ifBlank { error })
        } catch (e: Exception) {
            -1 to (e.message ?: "Gagal menjalankan perintah Shizuku")
        }
    }

    fun writeFflagSilently(context: Context, jsonContent: String): Boolean {
        FflagRepository.exportClientAppSettings(context, jsonContent)
        val env = checkEnvironment(context)
        if (!env.isShizukuRunning || !env.isShizukuGranted) return false

        val encodedJson = Base64.encodeToString(jsonContent.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val targetDir = "/storage/emulated/0/Android/data/$ROBLOX_PACKAGE/files/ClientSettings"
        val targetFile = "$targetDir/ClientAppSettings.json"
        val shellCmd = "mkdir -p \"$targetDir\" && echo \"$encodedJson\" | base64 -d > \"$targetFile\""
        val (code, _) = runShizukuShellCommand(shellCmd)
        return code == 0
    }

    fun buildPatchedApkDraft(context: Context, jsonContent: String): File? {
        return try {
            @Suppress("DEPRECATION")
            val appInfo = context.packageManager.getApplicationInfo(ROBLOX_PACKAGE, 0)
            val sourceApk = File(appInfo.sourceDir)
            if (!sourceApk.exists()) return null

            val patchDir = File(context.cacheDir, "patched_roblox")
            if (!patchDir.exists()) patchDir.mkdirs()
            val outApk = File(patchDir, "Roblox-Cloachy-Patched.apk")

            ZipFile(sourceApk).use { zipIn ->
                ZipOutputStream(outApk.outputStream().buffered()).use { zipOut ->
                    val entries = zipIn.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (entry.name == "assets/ClientSettings/ClientAppSettings.json") continue
                        if (entry.name.startsWith("META-INF/") && (entry.name.endsWith(".SF") || entry.name.endsWith(".RSA") || entry.name.endsWith(".DSA"))) {
                            continue
                        }
                        val newEntry = ZipEntry(entry.name)
                        zipOut.putNextEntry(newEntry)
                        if (!entry.isDirectory) {
                            zipIn.getInputStream(entry).use { it.copyTo(zipOut) }
                        }
                        zipOut.closeEntry()
                    }
                    val fflagEntry = ZipEntry("assets/ClientSettings/ClientAppSettings.json")
                    zipOut.putNextEntry(fflagEntry)
                    zipOut.write(jsonContent.toByteArray(Charsets.UTF_8))
                    zipOut.closeEntry()
                }
            }
            outApk
        } catch (_: Exception) {
            null
        }
    }

    fun injectAndLaunchRoblox(
        context: Context,
        jsonContent: String,
        engineMode: InjectorEngineMode,
        updatePolicy: UpdatePolicyMode
    ): LaunchResult {
        val env = checkEnvironment(context)
        val localSaved = FflagRepository.exportClientAppSettings(context, jsonContent)

        if (!env.isRobloxInstalled) {
            return LaunchResult(
                success = false,
                methodUsed = "Belum Terpasang",
                message = "Aplikasi Roblox (com.roblox.client) belum terpasang. JSON disimpan ke ${localSaved.name}."
            )
        }

        val encodedJson = Base64.encodeToString(jsonContent.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        var methodDesc = "Local Fallback"
        var injectStatusNote = ""

        if (env.isShizukuRunning && env.isShizukuGranted) {
            val targetDir = "/storage/emulated/0/Android/data/$ROBLOX_PACKAGE/files/ClientSettings"
            val targetFile = "$targetDir/ClientAppSettings.json"
            val shellCmd = buildString {
                append("mkdir -p \"$targetDir\" && ")
                append("echo \"$encodedJson\" | base64 -d > \"$targetFile\" && ")
                append("am force-stop $ROBLOX_PACKAGE")
            }
            val (code, err) = runShizukuShellCommand(shellCmd)
            if (code == 0) {
                methodDesc = if (engineMode == InjectorEngineMode.HYBRID) "Hybrid (Shizuku Direct)" else "Shizuku Direct"
                injectStatusNote = "FFlag disuntik ke data Roblox & sesi lama di-refresh"
            } else {
                if (engineMode == InjectorEngineMode.HYBRID || engineMode == InjectorEngineMode.APK_PATCHER) {
                    val patched = buildPatchedApkDraft(context, jsonContent)
                    methodDesc = if (patched != null) "Hybrid Patcher Ready" else "Local Export"
                    injectStatusNote = "Shizuku write terbatas ($err); paket patch siap di cache"
                } else {
                    injectStatusNote = "Gagal tulis Shizuku: $err"
                }
            }
        } else if (engineMode == InjectorEngineMode.APK_PATCHER) {
            val patched = buildPatchedApkDraft(context, jsonContent)
            methodDesc = if (patched != null) "APK Patcher" else "Local Export"
            injectStatusNote = if (patched != null) "Paket APK ter-patch dibuat (${patched.name})" else "Gagal membaca base APK"
        } else {
            methodDesc = "Local Export (Shizuku Off)"
            injectStatusNote = "Aktifkan Shizuku di Profil untuk auto-inject langsung ke Android/data"
        }

        val policyTag = if (updatePolicy == UpdatePolicyMode.SKIP_UPDATE) "Abaikan Update" else "Auto-Update"
        val launchIntent = context.packageManager.getLaunchIntentForPackage(ROBLOX_PACKAGE)
        return if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            LaunchResult(
                success = true,
                methodUsed = "$methodDesc · $policyTag",
                message = "Meluncurkan Roblox ($injectStatusNote)"
            )
        } else {
            LaunchResult(
                success = false,
                methodUsed = methodDesc,
                message = "Intent peluncuran Roblox tidak ditemukan."
            )
        }
    }
}
