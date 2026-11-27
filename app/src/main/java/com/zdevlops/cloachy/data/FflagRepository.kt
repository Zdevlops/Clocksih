package com.zdevlops.cloachy.data

import android.content.Context
import android.os.Environment
import com.zdevlops.cloachy.model.FflagItem
import com.zdevlops.cloachy.model.LightingMode
import com.zdevlops.cloachy.model.ShadowDistanceTier
import com.zdevlops.cloachy.model.TextureTier
import org.json.JSONObject
import java.io.File

object FflagRepository {

    fun defaultFlags(deviceRefreshHz: Int = 60): List<FflagItem> = listOf(
        FflagItem(
            key = "DFIntDebugFRMQualityLevelOverride",
            value = "5",
            defaultValue = "5",
            isLockedBuiltIn = true,
            minLimit = 1,
            maxLimit = 21,
            description = "Level kualitas grafik Roblox (1–21). Otomatis turun jika GPU > 80% atau 100%."
        ),
        FflagItem(
            key = "FFlagFixGraphicsQuality",
            value = "True",
            defaultValue = "True",
            isLockedBuiltIn = true,
            description = "Mengunci kualitas grafik agar setting bawaan di dalam game tidak menimpa."
        ),
        FflagItem(
            key = "DFIntTextureQualityOverride",
            value = "1",
            defaultValue = "1",
            isLockedBuiltIn = true,
            minLimit = 0,
            maxLimit = 3,
            description = "Level tekstur material: 0 (Low), 1 (Medium), 2 (High), 3 (Ultra). Mentok maksimal 3."
        ),
        FflagItem(
            key = "FIntRenderShadowIntensity",
            value = "50",
            defaultValue = "50",
            isLockedBuiltIn = true,
            minLimit = 0,
            maxLimit = 100,
            description = "Intensitas bayangan & jarak render (0 = Off, 50 = Standar, 100 = Maksimal)."
        ),
        FflagItem(
            key = "FFlagDebugForceFutureIsBrightPhase3",
            value = "False",
            defaultValue = "False",
            isLockedBuiltIn = true,
            description = "Pencahayaan & pantulan Future Is Bright (GPU intensif)."
        ),
        FflagItem(
            key = "FFlagDebugForceFutureIsBrightPhase2",
            value = "True",
            defaultValue = "True",
            isLockedBuiltIn = true,
            description = "Bayangan dinamis ShadowMap seimbang."
        ),
        FflagItem(
            key = "FFlagTextureQualityOverrideEnabled",
            value = "True",
            defaultValue = "True",
            isLockedBuiltIn = true,
            description = "Mengaktifkan override detail tekstur material."
        ),
        FflagItem(
            key = "DFIntTaskSchedulerTargetFps",
            value = deviceRefreshHz.toString(),
            defaultValue = deviceRefreshHz.toString(),
            isLockedBuiltIn = true,
            minLimit = 30,
            maxLimit = deviceRefreshHz.coerceIn(60, 240),
            description = "Target frame rate mengikuti refresh rate layar perangkat (${deviceRefreshHz} Hz)."
        ),
        FflagItem(
            key = "FFlagDisablePostFx",
            value = "False",
            defaultValue = "False",
            isLockedBuiltIn = true,
            description = "Mematikan efek bloom/blur pasca-render saat GPU terbebani."
        )
    )

    fun clampFlagValue(key: String, rawValue: String, minOverride: Int? = null, maxOverride: Int? = null): String {
        val trimmed = rawValue.trim()
        if (trimmed.equals("true", ignoreCase = true)) return "True"
        if (trimmed.equals("false", ignoreCase = true)) return "False"

        val parsedInt = trimmed.toIntOrNull() ?: return trimmed.ifEmpty { "True" }

        val (minVal, maxVal) = when {
            minOverride != null && maxOverride != null -> minOverride to maxOverride
            key.equals("DFIntDebugFRMQualityLevelOverride", ignoreCase = true) -> 1 to 21
            key.equals("DFIntTextureQualityOverride", ignoreCase = true) -> 0 to 3
            key.equals("FIntRenderShadowIntensity", ignoreCase = true) -> 0 to 100
            key.equals("DFIntTaskSchedulerTargetFps", ignoreCase = true) -> 30 to 240
            key.contains("TextureQuality", ignoreCase = true) -> 0 to 3
            key.contains("FRMQualityLevel", ignoreCase = true) -> 1 to 21
            else -> -1000 to 1000
        }
        return parsedInt.coerceIn(minVal, maxVal).toString()
    }

    fun updateFlagInternal(list: List<FflagItem>, key: String, newValue: String): List<FflagItem> {
        return list.map { item ->
            if (item.key.equals(key, ignoreCase = true)) {
                val clamped = clampFlagValue(item.key, newValue, item.minLimit, item.maxLimit)
                item.copy(value = clamped)
            } else {
                item
            }
        }
    }

    fun addOrUpdateManualFlag(list: List<FflagItem>, key: String, value: String): Pair<List<FflagItem>, String> {
        val trimmedKey = key.trim()
        val existing = list.find { it.key.equals(trimmedKey, ignoreCase = true) }

        if (existing != null && existing.isLockedBuiltIn) {
            return list to "Flag bawaan \"$trimmedKey\" terkunci. Atur lewat tab Visual atau Preset."
        }

        val clampedVal = clampFlagValue(trimmedKey, value)
        return if (existing != null) {
            val updated = list.map {
                if (it.key.equals(trimmedKey, ignoreCase = true)) it.copy(value = clampedVal) else it
            }
            updated to "Manual FFlag \"$trimmedKey\" diperbarui ke $clampedVal"
        } else {
            val newItem = FflagItem(
                key = trimmedKey,
                value = clampedVal,
                defaultValue = clampedVal,
                isLockedBuiltIn = false,
                description = "Manual FFlag tambahan pengguna (nilai otomatis dibatasi batas aman)."
            )
            (listOf(newItem) + list) to "Manual FFlag \"$trimmedKey\" = $clampedVal ditambahkan"
        }
    }

    fun removeManualFlag(list: List<FflagItem>, key: String): List<FflagItem> {
        return list.filterNot { !it.isLockedBuiltIn && it.key.equals(key, ignoreCase = true) }
    }

    fun applyLighting(list: List<FflagItem>, mode: LightingMode): List<FflagItem> {
        val withP3 = updateFlagInternal(list, "FFlagDebugForceFutureIsBrightPhase3", if (mode == LightingMode.FUTURE) "True" else "False")
        return updateFlagInternal(withP3, "FFlagDebugForceFutureIsBrightPhase2", if (mode == LightingMode.SHADOW_MAP) "True" else "False")
    }

    fun applyTexture(list: List<FflagItem>, tier: TextureTier): List<FflagItem> {
        return updateFlagInternal(list, "DFIntTextureQualityOverride", tier.flagVal)
    }

    fun applyShadowDistance(list: List<FflagItem>, tier: ShadowDistanceTier): List<FflagItem> {
        return updateFlagInternal(list, "FIntRenderShadowIntensity", tier.flagVal)
    }

    fun toPrettyJson(flags: List<FflagItem>): String {
        val root = JSONObject()
        for (item in flags) {
            val v = item.value.trim()
            when {
                v.equals("true", ignoreCase = true) -> root.put(item.key, true)
                v.equals("false", ignoreCase = true) -> root.put(item.key, false)
                v.toIntOrNull() != null -> root.put(item.key, v.toInt())
                else -> root.put(item.key, v)
            }
        }
        return root.toString(2)
    }

    fun exportClientAppSettings(context: Context, jsonContent: String): File {
        val outDir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), "ClientSettings")
        if (!outDir.exists()) outDir.mkdirs()
        val outFile = File(outDir, "ClientAppSettings.json")
        outFile.writeText(jsonContent)
        return outFile
    }
}
