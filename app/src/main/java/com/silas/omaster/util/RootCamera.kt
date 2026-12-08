package com.silas.omaster.util

import android.content.Context
import com.silas.omaster.R
import com.silas.omaster.model.MasterPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.zip.CRC32

/**
 * Root 版导入：把预设参数直接写进 OPPO / 一加相机大师模式的 MMKV 文件。
 *
 * 相机数据：
 *  - /data/user/0/com.oplus.camera/files/mmkv/com.oplus.camera_preferences_0（当前值，_0）
 *  - /data/user/0/com.oplus.camera/files/mmkv/mmkv（各风格独立参数，per-style 键）
 */
object RootCamera {

    // 注意：应用进程的 mount namespace 里没有 /data/data（只有 /data/user/0），
    // 用 /data/data 会让 stat/cp 全部报 No such file or directory。
    private const val CAM_ROOT = "/data/user/0/com.oplus.camera"
    private const val CAM_MMKV_DIR = "/data/user/0/com.oplus.camera/files/mmkv"
    private const val CAM_FILE = "/data/user/0/com.oplus.camera/files/mmkv/com.oplus.camera_preferences_0"
    private const val CRC_FILE = "$CAM_FILE.crc"
    private const val MMKV2_FILE = "/data/user/0/com.oplus.camera/files/mmkv/mmkv"
    private const val MMKV2_CRC = "$MMKV2_FILE.crc"
    private const val FILE_SIZE = 16384

    private const val K_INTENSITY = "key_master_mode_effect_filter_intensity"
    private const val K_CONTRAST = "key_master_mode_effect_contrast"
    private const val K_SATURATION = "key_master_mode_effect_saturation"
    private const val K_COLD_WARM = "key_master_mode_effect_cold_warm"
    private const val K_CYAN_MAGENTA = "key_master_mode_effect_cyan_magenta"
    private const val K_SHARPNESS = "key_master_mode_effect_sharpness"
    private const val K_VIGNETTE = "key_master_mode_effect_vignette"
    private const val K_SOFT = "key_master_mode_effect_soft_light_type"
    private const val K_STYLE = "key_master_mode_current_preset_key"

    /** 滤镜（风格）中文名 -> 相机风格文件名 */
    private val STYLE_FILES = mapOf(
        "标准" to "",
        "清新" to "fuji_cc.bin",
        "复古" to "fuji-nc.bin",
        "通透" to "fuji-proNegHi.bin",
        "明艳" to "fuji-eterna-v2.cube.rgb.bin",
        "童话" to "meicam.child.bin",
        "人文" to "kodak.cube.rgb.bin",
        "自然" to "natural.cube.rgb.bin",
        "美味" to "gourmet.cube.rgb.bin",
        "冷调" to "vivid-cool.cube.rgb.bin",
        "暖调" to "vivid-warm.cube.rgb.bin",
        "浓郁" to "",
        "高级灰" to "morandi.cube.rgb.bin",
        "黑白" to "blackandwhite.cube.rgb.bin",
        "单色" to "mono.cube.rgb.bin",
        "赛博朋克" to "cyberpunk-kitsch-3.1.CUBE.rgb.bin",
        "霓虹" to "",
        "原图" to ""
    )

    data class Values(
        val intensity: Int? = null,
        val contrast: Int? = null,
        val saturation: Int? = null,
        val coldWarm: Int? = null,
        val cyanMagenta: Int? = null,
        val sharpness: Int? = null,
        val vignette: Int? = null,
        val softLight: String? = null,
        val styleFile: String? = null,
        val styleName: String? = null
    )

    data class ImportResult(
        val ok: Boolean,
        val message: String,
        /** 首次使用：相机还没生成大师模式配置文件，需要先让用户打开一次相机 */
        val needMasterMode: Boolean = false
    )

    /** 相机大师模式当前参数快照（用于「我的配置」导出 / 导入） */
    data class Snapshot(
        val intensity: Int? = null,
        val contrast: Int? = null,
        val saturation: Int? = null,
        val coldWarm: Int? = null,
        val cyanMagenta: Int? = null,
        val sharpness: Int? = null,
        val vignette: Int? = null,
        val softLight: String? = null,
        val presetKey: String? = null,
        val styleName: String? = null,
        /** 当前值文件里全部 key_master_mode_* 的原始值（Base64），保证导出完整 */
        val values: Map<String, String> = emptyMap(),
        /** per-style 文件里全部 key_master_mode_* 的原始值（Base64），覆盖所有风格 */
        val styleValues: Map<String, String> = emptyMap()
    )

    data class SnapshotResult(
        val ok: Boolean,
        val message: String,
        val snapshot: Snapshot? = null
    )

    /* ======================= 预设 -> 相机参数 ======================= */

    fun valuesFromPreset(context: Context, preset: MasterPreset): Values? {
        val found = HashMap<String, String>()

        preset.sections?.forEach { section ->
            section.items.forEach { item ->
                val key = labelKey(context, item.label)
                if (key != null && !found.containsKey(key)) found[key] = item.value
            }
        }
        preset.filter?.let { if (!found.containsKey("filter")) found["filter"] = it }
        preset.softLight?.let { if (!found.containsKey("soft")) found["soft"] = it }
        preset.tone?.let { if (!found.containsKey("tone")) found["tone"] = it.toString() }
        preset.saturation?.let { if (!found.containsKey("saturation")) found["saturation"] = it.toString() }
        preset.warmCool?.let { if (!found.containsKey("warm")) found["warm"] = it.toString() }
        preset.cyanMagenta?.let { if (!found.containsKey("cyan")) found["cyan"] = it.toString() }
        preset.sharpness?.let { if (!found.containsKey("sharp")) found["sharp"] = it.toString() }
        preset.vignette?.let { if (!found.containsKey("vignette")) found["vignette"] = it }

        var styleName: String? = null
        var intensity: Int? = null
        found["filter"]?.let { raw ->
            intensity = Regex("(\\d+)\\s*%").find(raw)?.groupValues?.get(1)?.toIntOrNull()
            styleName = raw.replace(Regex("\\s*\\d+\\s*%?\\s*$"), "").trim().ifEmpty { null }
        }

        val styleFile = styleName?.let { styleFileMap(context)[it] }

        val softLight = found["soft"]?.let { softEnum(context, it) }
        val vignette = found["vignette"]?.let { vignetteInt(context, it) }

        val values = Values(
            intensity = intensity,
            contrast = num(found["tone"]),
            saturation = num(found["saturation"]),
            coldWarm = num(found["warm"]),
            cyanMagenta = num(found["cyan"]),
            sharpness = num(found["sharp"]),
            vignette = vignette,
            softLight = softLight,
            styleFile = styleFile,
            styleName = styleName
        )

        val hasAny = listOf(
            values.intensity, values.contrast, values.saturation, values.coldWarm,
            values.cyanMagenta, values.sharpness, values.vignette, values.softLight
        ).any { it != null }

        return if (hasAny) values else null
    }

    private fun labelKey(context: Context, label: String): String? {
        val raw = label.trim()
        if (raw.startsWith("@string/")) {
            return when (raw.removePrefix("@string/")) {
                "param_filter" -> "filter"
                "param_soft_light" -> "soft"
                "param_tone_curve" -> "tone"
                "param_saturation" -> "saturation"
                "param_warm_cool" -> "warm"
                "param_cyan_magenta" -> "cyan"
                "param_sharpness" -> "sharp"
                "param_vignette" -> "vignette"
                else -> null
            }
        }
        return when (raw) {
            context.getString(R.string.param_filter), "滤镜" -> "filter"
            context.getString(R.string.param_soft_light), "柔光" -> "soft"
            context.getString(R.string.param_tone_curve), "影调" -> "tone"
            context.getString(R.string.param_saturation), "饱和度", "饱和" -> "saturation"
            context.getString(R.string.param_warm_cool), "冷暖" -> "warm"
            context.getString(R.string.param_cyan_magenta), "青品" -> "cyan"
            context.getString(R.string.param_sharpness), "锐度" -> "sharp"
            context.getString(R.string.param_vignette), "暗角" -> "vignette"
            else -> null
        }
    }

    private fun styleFileMap(context: Context): Map<String, String> {
        val map = HashMap<String, String>()
        STYLE_FILES.forEach { (cn, file) ->
            map[cn] = file
            val resId = PresetI18n.getFilterResId(cn)
            if (resId != null) map[context.getString(resId)] = file
        }
        return map
    }

    private fun softEnum(context: Context, value: String?): String? {
        val v = value?.trim() ?: return null
        return when (v) {
            context.getString(R.string.soft_none), "无", "None", "Off", "No" -> "default"
            context.getString(R.string.soft_gentle), "柔美", "Soft", "Gentle" -> "roumei"
            context.getString(R.string.soft_dreamy), "梦幻", "Dreamy" -> "menghuan"
            context.getString(R.string.soft_hazy), "朦胧", "Hazy" -> "menglong"
            else -> null
        }
    }

    private fun vignetteInt(context: Context, value: String?): Int? {
        val v = value?.trim() ?: return null
        return when (v) {
            context.getString(R.string.vignette_on), "开", "On" -> 101
            context.getString(R.string.vignette_off), "关", "Off" -> 100
            else -> null
        }
    }

    private fun num(s: String?): Int? = s?.trim()?.replace("+", "")?.toIntOrNull()

    /* ======================= Root 写入 ======================= */

    suspend fun importPreset(context: Context, preset: MasterPreset): ImportResult {
        val values = valuesFromPreset(context, preset)
            ?: return ImportResult(false, "这个预设没有可识别的调色参数")
        return writeValuesToCamera(context, values)
    }

    /**
     * 导入「我的配置」里的相机参数快照
     */
    suspend fun importSnapshot(context: Context, snapshot: Snapshot): ImportResult {
        if (snapshot.values.isNotEmpty() || snapshot.styleValues.isNotEmpty()) {
            return withContext(Dispatchers.IO) { restoreRawSnapshot(context, snapshot) }
        }

        val values = Values(
            intensity = snapshot.intensity,
            contrast = snapshot.contrast,
            saturation = snapshot.saturation,
            coldWarm = snapshot.coldWarm,
            cyanMagenta = snapshot.cyanMagenta,
            sharpness = snapshot.sharpness,
            vignette = snapshot.vignette,
            softLight = snapshot.softLight?.takeIf { it.isNotBlank() },
            styleFile = styleFileFor(snapshot.presetKey) ?: styleFileFor(snapshot.styleName),
            styleName = styleNameFor(snapshot.presetKey) ?: snapshot.styleName
        )
        val hasAny = listOf(
            values.intensity, values.contrast, values.saturation, values.coldWarm,
            values.cyanMagenta, values.sharpness, values.vignette, values.softLight
        ).any { it != null }
        if (!hasAny) return ImportResult(false, "配置里没有可写入的相机参数")
        return writeValuesToCamera(context, values)
    }

    private suspend fun writeValuesToCamera(context: Context, values: Values): ImportResult =
        withContext(Dispatchers.IO) {
            try {
                val id = sh("id")
                if (!id.out.contains("uid=0")) {
                    return@withContext ImportResult(false, "未获得 root：请在 KernelSU / SukiSU 中允许本应用授权")
                }

                val owner = sh("stat -c %u:%g '$CAM_FILE'").out.trim()
                if (!Regex("\\d+:\\d+").matches(owner)) {
                    // 首次使用：相机还没写过大师模式参数，配置文件不存在。
                    // 这里只做目录准备，不伪造 MMKV 文件，避免写坏相机配置。
                    val camDir = sh("stat -c %u:%g '$CAM_ROOT'").out.trim()
                    if (!Regex("\\d+:\\d+").matches(camDir)) {
                        return@withContext ImportResult(
                            false,
                            "没有找到 OPPO / 一加相机（com.oplus.camera），无法导入"
                        )
                    }
                    sh(
                        "mkdir -p '$CAM_MMKV_DIR' && " +
                            "chown \${camDir} '$CAM_MMKV_DIR' && " +
                            "chmod 771 '$CAM_MMKV_DIR' && " +
                            "restorecon -R '$CAM_MMKV_DIR' 2>/dev/null; echo PREP_OK"
                    )
                    return@withContext ImportResult(
                        false,
                        "相机还没生成大师模式参数。请先在相机里打开一次「大师模式」（随便动一下参数再退出），然后回到这里重新点导入。",
                        needMasterMode = true
                    )
                }

                val work = File(context.filesDir, "rootwork").apply { mkdirs() }

                val adds = LinkedHashMap<String, ByteArray>()
                values.intensity?.let { adds[K_INTENSITY] = intBytes(it.toLong()) }
                values.contrast?.let { adds[K_CONTRAST] = intBytes(it.toLong()) }
                values.saturation?.let { adds[K_SATURATION] = intBytes(it.toLong()) }
                values.coldWarm?.let { adds[K_COLD_WARM] = intBytes(it.toLong()) }
                values.cyanMagenta?.let { adds[K_CYAN_MAGENTA] = intBytes(it.toLong()) }
                values.sharpness?.let { adds[K_SHARPNESS] = intBytes(it.toLong()) }
                values.vignette?.let { adds[K_VIGNETTE] = intBytes(it.toLong()) }
                values.softLight?.let { adds[K_SOFT] = strBytes(it) }

                writeMmkv(work, CAM_FILE, CRC_FILE, adds, "cam0")

                val styleFile = values.styleFile
                if (!styleFile.isNullOrEmpty()) {
                    val perStyle = LinkedHashMap<String, ByteArray>()
                    val prefix = "key_master_mode_effect_"
                    values.intensity?.let { perStyle["${prefix}filter_intensity_$styleFile"] = intBytes(it.toLong()) }
                    values.contrast?.let { perStyle["${prefix}contrast_$styleFile"] = intBytes(it.toLong()) }
                    values.saturation?.let { perStyle["${prefix}saturation_$styleFile"] = intBytes(it.toLong()) }
                    values.coldWarm?.let { perStyle["${prefix}cold_warm_$styleFile"] = intBytes(it.toLong()) }
                    values.cyanMagenta?.let { perStyle["${prefix}cyan_magenta_$styleFile"] = intBytes(it.toLong()) }
                    values.sharpness?.let { perStyle["${prefix}sharpness_$styleFile"] = intBytes(it.toLong()) }
                    values.vignette?.let { perStyle["${prefix}vignette_$styleFile"] = intBytes(it.toLong()) }
                    perStyle["${prefix}soft_light_$styleFile"] = strBytes(values.softLight ?: "default")
                    writeMmkv(work, MMKV2_FILE, MMKV2_CRC, perStyle, "cam2")
                }

                sh("am force-stop com.oplus.camera")

                val hint = values.styleName?.let { "，风格请在相机内选择「$it」" } ?: ""
                ImportResult(true, "已写入相机$hint，重新打开相机后生效")
            } catch (t: Throwable) {
                ImportResult(false, "导入失败：${t.message ?: t}")
            }
        }

    /* ======================= 我的配置（相机参数快照） ======================= */

    suspend fun readSnapshot(context: Context): SnapshotResult = withContext(Dispatchers.IO) {
        try {
            val id = sh("id")
            if (!id.out.contains("uid=0")) {
                return@withContext SnapshotResult(false, "未获得 root：请在 KernelSU / SukiSU 中允许本应用授权")
            }

            val work = File(context.filesDir, "rootwork").apply { mkdirs() }
            val data = copyOut(work, CAM_FILE, "camread.bin")
            val parsed = parse(data)
            if (parsed.entries <= 0) return@withContext SnapshotResult(false, "相机参数解析失败")

            fun intOf(key: String): Int? = parsed.last[key]?.let { intValue(it) }
            fun strOf(key: String): String? = parsed.last[key]?.let { strValue(it) }

            // 所有大师模式相关的键都原样导出（Base64），保证配置完整
            val mainValues = collectMasterKeys(parsed)

            val perStyleValues = try {
                val styleParsed = parse(copyOut(work, MMKV2_FILE, "cam2read.bin"))
                collectMasterKeys(styleParsed)
            } catch (t: Throwable) {
                emptyMap()
            }

            val presetKey = strOf(K_STYLE)?.takeIf { it.isNotBlank() }
            val snapshot = Snapshot(
                intensity = intOf(K_INTENSITY),
                contrast = intOf(K_CONTRAST),
                saturation = intOf(K_SATURATION),
                coldWarm = intOf(K_COLD_WARM),
                cyanMagenta = intOf(K_CYAN_MAGENTA),
                sharpness = intOf(K_SHARPNESS),
                vignette = intOf(K_VIGNETTE),
                softLight = strOf(K_SOFT),
                presetKey = presetKey,
                styleName = styleNameFor(presetKey),
                values = mainValues,
                styleValues = perStyleValues
            )
            SnapshotResult(true, "读取相机配置成功", snapshot)
        } catch (t: Throwable) {
            SnapshotResult(false, "读取相机配置失败：${t.message ?: t}")
        }
    }

    /**
     * 导出/恢复用的键值集合。
     *
     * 之前只收 `key_master_mode_*`，导出的不是全套配置；现在按「整份 MMKV」导出，
     * 这样才能真正整套备份与整套还原。值统一 Base64，二进制也能原样往返。
     */
    private fun collectMasterKeys(parsed: Parsed): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        parsed.last.forEach { (key, value) ->
            out[key] = android.util.Base64.encodeToString(value, android.util.Base64.NO_WRAP)
        }
        return out
    }

    private fun restoreRawSnapshot(context: Context, snapshot: Snapshot): ImportResult {
        return try {
            val id = sh("id")
            if (!id.out.contains("uid=0")) {
                return ImportResult(false, "未获得 root：请在 KernelSU / SukiSU 中允许本应用授权")
            }
            val owner = sh("stat -c %u:%g '$CAM_FILE'").out.trim()
            if (!Regex("\\d+:\\d+").matches(owner)) {
                return ImportResult(false, "找不到相机参数文件（可能不是 OPPO / 一加相机）")
            }

            val work = File(context.filesDir, "rootwork").apply { mkdirs() }
            val mainAdds = decodeMap(snapshot.values)
            if (mainAdds.isNotEmpty()) {
                writeMmkv(work, CAM_FILE, CRC_FILE, mainAdds, "cam0")
            }
            val styleAdds = decodeMap(snapshot.styleValues)
            if (styleAdds.isNotEmpty()) {
                writeMmkv(work, MMKV2_FILE, MMKV2_CRC, styleAdds, "cam2")
            }
            sh("am force-stop com.oplus.camera")

            val total = mainAdds.size + styleAdds.size
            ImportResult(true, "已恢复相机配置（$total 项），重新打开相机后生效")
        } catch (t: Throwable) {
            ImportResult(false, "恢复失败：${t.message ?: t}")
        }
    }

    private fun decodeMap(map: Map<String, String>): LinkedHashMap<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        map.forEach { (key, base64) ->
            try {
                out[key] = android.util.Base64.decode(base64, android.util.Base64.NO_WRAP)
            } catch (_: Throwable) {
            }
        }
        return out
    }

    fun snapshotToJson(snapshot: Snapshot): String {
        val o = org.json.JSONObject()
        o.put("type", "omaster-cam-config")
        o.put("version", 2)
        o.put(
            "exportedAt",
            java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.CHINA)
                .format(java.util.Date())
        )
        snapshot.intensity?.let { o.put("filter_intensity", it) }
        snapshot.contrast?.let { o.put("contrast", it) }
        snapshot.saturation?.let { o.put("saturation", it) }
        snapshot.coldWarm?.let { o.put("cold_warm", it) }
        snapshot.cyanMagenta?.let { o.put("cyan_magenta", it) }
        snapshot.sharpness?.let { o.put("sharpness", it) }
        snapshot.vignette?.let { o.put("vignette", it) }
        snapshot.softLight?.let { o.put("soft_light_type", it) }
        o.put("preset_key", snapshot.presetKey ?: "")
        o.put("style_name", snapshot.styleName ?: "")

        val valuesJson = org.json.JSONObject()
        snapshot.values.forEach { (key, value) -> valuesJson.put(key, value) }
        o.put("values", valuesJson)

        val styleJson = org.json.JSONObject()
        snapshot.styleValues.forEach { (key, value) -> styleJson.put(key, value) }
        o.put("styleValues", styleJson)

        return o.toString(2)
    }

    fun snapshotFromJson(text: String): Snapshot? {
        return try {
            val o = org.json.JSONObject(text)
            if (o.optString("type") != "omaster-cam-config") return null

            fun intOf(key: String): Int? = if (o.has(key)) o.optInt(key) else null

            fun readMap(key: String): Map<String, String> {
                val obj = o.optJSONObject(key) ?: return emptyMap()
                val out = LinkedHashMap<String, String>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    out[k] = obj.optString(k)
                }
                return out
            }

            val presetKey = o.optString("preset_key").takeIf { it.isNotBlank() }
            Snapshot(
                intensity = intOf("filter_intensity"),
                contrast = intOf("contrast"),
                saturation = intOf("saturation"),
                coldWarm = intOf("cold_warm"),
                cyanMagenta = intOf("cyan_magenta"),
                sharpness = intOf("sharpness"),
                vignette = intOf("vignette"),
                softLight = o.optString("soft_light_type").takeIf { it.isNotBlank() },
                presetKey = presetKey,
                styleName = o.optString("style_name").takeIf { it.isNotBlank() }
                    ?: styleNameFor(presetKey),
                values = readMap("values"),
                styleValues = readMap("styleValues")
            )
        } catch (t: Throwable) {
            null
        }
    }

    private fun styleFileFor(name: String?): String? {
        val key = name?.trim() ?: return null
        if (key.isEmpty()) return null
        STYLE_FILES[key]?.let { return it }
        return STYLE_FILES.entries.firstOrNull {
            it.value.isNotEmpty() && it.value.equals(key, ignoreCase = true)
        }?.value
    }

    private fun styleNameFor(presetKey: String?): String? {
        val key = presetKey?.trim() ?: return null
        if (key.isEmpty()) return null
        if (STYLE_FILES.containsKey(key)) return key
        return STYLE_FILES.entries.firstOrNull {
            it.value.isNotEmpty() && it.value.equals(key, ignoreCase = true)
        }?.key
    }


    private fun writeMmkv(
        work: File,
        camPath: String,
        camCrc: String,
        adds: Map<String, ByteArray>,
        tag: String
    ) {
        if (adds.isEmpty()) return

        val uid = android.os.Process.myUid()
        val bin = File(work, "$tag.bin")
        val crc = File(work, "$tag.crc")

        val cp = "cp -f '$camPath' '${bin.absolutePath}' && chown $uid '${bin.absolutePath}'" +
                " && chmod 600 '${bin.absolutePath}'" +
                " && cp -f '$camCrc' '${crc.absolutePath}' && chown $uid '${crc.absolutePath}'" +
                " && chmod 600 '${crc.absolutePath}' && echo COPY_OK"
        val r = sh(cp)
        if (!r.out.contains("COPY_OK")) throw IllegalStateException("读取相机文件失败：${r.out.take(160)}")

        val orig = readAll(bin)
        val parsed = parse(orig)
        if (parsed.entries <= 0) throw IllegalStateException("相机参数解析失败")

        val result = compose(orig, parsed, adds)
        val crcFile = readAll(crc)
        if (crcFile.size < 4) throw IllegalStateException("相机 crc 文件异常")

        val crc32 = CRC32()
        crc32.update(result, 4, getIntLE(result))
        val cv = crc32.value
        crcFile[0] = (cv and 0xFF).toByte()
        crcFile[1] = ((cv shr 8) and 0xFF).toByte()
        crcFile[2] = ((cv shr 16) and 0xFF).toByte()
        crcFile[3] = ((cv shr 24) and 0xFF).toByte()

        val newBin = File(work, "${tag}_new.bin")
        val newCrc = File(work, "${tag}_new.crc")
        writeAll(newBin, result)
        writeAll(newCrc, crcFile)

        val owner = sh("stat -c %u:%g '$camPath'").out.trim()
        if (!Regex("\\d+:\\d+").matches(owner)) throw IllegalStateException("取不到相机文件属主")

        val cmd = "am force-stop com.oplus.camera; " +
                "cp -f '${newBin.absolutePath}' '$camPath' && echo BIN_OK; " +
                "cp -f '${newCrc.absolutePath}' '$camCrc' && echo CRC_OK; " +
                "chown $owner '$camPath' '$camCrc'; " +
                "chmod 600 '$camPath' '$camCrc'; " +
                "restorecon '$camPath' '$camCrc' 2>/dev/null; " +
                "am force-stop com.oplus.camera; echo APPLY_DONE"
        val r2 = sh(cmd, 40)
        if (!r2.out.contains("BIN_OK") || !r2.out.contains("CRC_OK") || !r2.out.contains("APPLY_DONE")) {
            throw IllegalStateException("写回相机失败：${r2.out.take(200)}")
        }
    }

    private fun copyOut(work: File, path: String, name: String): ByteArray {
        val bin = File(work, name)
        val uid = android.os.Process.myUid()
        val cmd = "cp -f '$path' '${bin.absolutePath}' && chown $uid '${bin.absolutePath}'" +
                " && chmod 600 '${bin.absolutePath}' && echo COPY_OK"
        val r = sh(cmd)
        if (!r.out.contains("COPY_OK")) throw IllegalStateException("读取相机文件失败：${r.out.take(160)}")
        return readAll(bin)
    }

    private fun intValue(v: ByteArray): Int {
        if (v.isEmpty()) return 0
        var value = 0L
        var shift = 0
        for (b in v) {
            value = value or ((b.toInt() and 0x7F).toLong() shl shift)
            if ((b.toInt() and 0x80) == 0) break
            shift += 7
        }
        return value.toInt()
    }

    private fun strValue(v: ByteArray): String {
        if (v.isEmpty()) return ""
        val pos = intArrayOf(0)
        val len = readVarint(v, pos, v.size)
        if (len < 0 || pos[0] + len > v.size) return ""
        return String(v, pos[0], len.toInt(), StandardCharsets.UTF_8)
    }

    /* ======================= MMKV v1 ======================= */

    private class Parsed {
        var n: Int = 0
        var entries: Int = 0
        val last = LinkedHashMap<String, ByteArray>()
    }

    private fun parse(b: ByteArray): Parsed {
        val ps = Parsed()
        if (b.size < 8) return ps
        ps.n = getIntLE(b)
        val limit = minOf(4 + ps.n, b.size)
        val pos = intArrayOf(8)
        while (pos[0] < limit) {
            val start = pos[0]
            val kl = readVarint(b, pos, limit)
            if (kl <= 0 || kl > 8192 || pos[0] + kl > limit) break
            val key = String(b, pos[0], kl.toInt(), StandardCharsets.UTF_8)
            pos[0] += kl.toInt()
            val vl = readVarint(b, pos, limit)
            if (vl < 0 || vl > 2_000_000 || pos[0] + vl > limit) break
            val value = b.copyOfRange(pos[0], pos[0] + vl.toInt())
            pos[0] += vl.toInt()
            ps.last[key] = value
            ps.entries++
            if (pos[0] <= start) break
        }
        return ps
    }

    private fun compose(orig: ByteArray, ps: Parsed, adds: Map<String, ByteArray>): ByteArray {
        val capacity = maxOf(orig.size, FILE_SIZE)
        val merged = LinkedHashMap<String, ByteArray>(ps.last)
        adds.forEach { (k, v) -> merged[k] = v }

        val body = ByteArrayOutputStream()
        merged.forEach { (k, v) ->
            val kv = kv(k, v)
            body.write(kv, 0, kv.size)
        }
        if (8 + body.size() > capacity) throw IllegalStateException("预设数据过大")

        val out = ByteArray(capacity)
        System.arraycopy(orig, 4, out, 4, 4)
        val bb = body.toByteArray()
        System.arraycopy(bb, 0, out, 8, bb.size)
        putIntLE(out, 0, bb.size + 4)
        return out
    }

    private fun kv(key: String, value: ByteArray): ByteArray {
        val kb = key.toByteArray(StandardCharsets.UTF_8)
        val o = ByteArrayOutputStream()
        writeVarint(o, kb.size.toLong())
        o.write(kb, 0, kb.size)
        writeVarint(o, value.size.toLong())
        o.write(value, 0, value.size)
        return o.toByteArray()
    }

    private fun intBytes(v: Long): ByteArray {
        val o = ByteArrayOutputStream()
        writeVarint(o, v)
        return o.toByteArray()
    }

    private fun strBytes(s: String): ByteArray {
        val b = s.toByteArray(StandardCharsets.UTF_8)
        val o = ByteArrayOutputStream()
        writeVarint(o, b.size.toLong())
        o.write(b, 0, b.size)
        return o.toByteArray()
    }

    private fun writeVarint(o: ByteArrayOutputStream, value: Long) {
        var u = value
        while ((u and 0x7FL.inv()) != 0L) {
            o.write(((u and 0x7F) or 0x80).toInt())
            u = u ushr 7
        }
        o.write(u.toInt())
    }

    private fun readVarint(b: ByteArray, pos: IntArray, limit: Int): Long {
        var v = 0L
        var shift = 0
        while (pos[0] < limit) {
            val x = b[pos[0]++].toInt() and 0xFF
            v = v or ((x and 0x7F).toLong() shl shift)
            if ((x and 0x80) == 0) return v
            shift += 7
            if (shift > 63) return -1
        }
        return -1
    }

    private fun getIntLE(b: ByteArray): Int =
        (b[0].toInt() and 0xFF) or
                ((b[1].toInt() and 0xFF) shl 8) or
                ((b[2].toInt() and 0xFF) shl 16) or
                ((b[3].toInt() and 0xFF) shl 24)

    private fun putIntLE(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xFF).toByte()
        b[off + 1] = ((v shr 8) and 0xFF).toByte()
        b[off + 2] = ((v shr 16) and 0xFF).toByte()
        b[off + 3] = ((v shr 24) and 0xFF).toByte()
    }

    /* ======================= 文件 / su ======================= */

    private class ShellOut(val code: Int, val out: String)

    /** 探测到的可用 su 调用形式，避免每次命令都猜一遍 */
    @Volatile
    private var suVariant: Array<String>? = null

    private fun sh(cmd: String, timeoutSec: Long = 25): ShellOut {
        // KernelSU / SukiSU 的 su 不接受 Magisk 的 -M，先试通用形式再退回 Magisk 形式
        val variants = suVariant?.let { listOf(it) }
            ?: listOf(
                // 优先 -M（挂载主命名空间）：应用进程的 namespace 里看不到别的 app 的
                // /data/user/0/<pkg>，直接用 su -c 会 stat 报 No such file or directory。
                arrayOf("su", "-M", "-c"),
                arrayOf("su", "-c"),
                arrayOf("su", "0", "-c")
            )

        var last = ShellOut(-1, "EX: su not available")
        for (v in variants) {
            val r = execSu(v, cmd, timeoutSec)
            android.util.Log.d(
                "RootCamera",
                "su(${v.joinToString(" ")}) cmd=${cmd.take(80)} -> code=${r.code} out=${r.out.trim().take(120)}"
            )
            if (r.code == 0 || r.out.contains("uid=0")) {
                suVariant = v
                return r
            }
            last = r
        }
        return last
    }

    private fun execSu(args: Array<String>, cmd: String, timeoutSec: Long): ShellOut {
        return try {
            val p = ProcessBuilder(*(args + cmd)).redirectErrorStream(true).start()
            val sb = StringBuilder()
            val reader = p.inputStream.bufferedReader(StandardCharsets.UTF_8)
            val t = Thread {
                try {
                    var line = reader.readLine()
                    while (line != null) {
                        sb.append(line).append('\n')
                        line = reader.readLine()
                    }
                } catch (_: Exception) {
                }
            }
            t.start()
            val done = p.waitFor(timeoutSec, TimeUnit.SECONDS)
            if (!done) p.destroy()
            t.join(1500)
            ShellOut(if (done) p.exitValue() else -1, sb.toString())
        } catch (t: Throwable) {
            ShellOut(-1, "EX: ${t.message}")
        }
    }

    private fun readAll(f: File): ByteArray {
        FileInputStream(f).use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var n: Int
            while (true) {
                n = input.read(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }
    }

    private fun writeAll(f: File, data: ByteArray) {
        FileOutputStream(f).use { out ->
            out.write(data)
            out.flush()
        }
    }
}
