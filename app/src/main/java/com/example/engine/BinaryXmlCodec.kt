package com.example.engine

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * Android Binary XML (AXML) encoder and decoder for AndroidManifest.xml.
 * Attributes on each tag are sorted by Android framework resource ID (ascending) so
 * Android's ResXMLTree binary search resolves every attribute reliably.
 */
object BinaryXmlCodec {
    private const val CHUNK_AXML_FILE = 0x00080003
    private const val CHUNK_STRING_POOL = 0x001C0001
    private const val CHUNK_RESOURCE_IDS = 0x00080180
    private const val CHUNK_START_NAMESPACE = 0x00100100
    private const val CHUNK_END_NAMESPACE = 0x00100101
    private const val CHUNK_START_TAG = 0x00100102
    private const val CHUNK_END_TAG = 0x00100103

    private const val ATTR_TYPE_REFERENCE = 0x01
    private const val ATTR_TYPE_STRING = 0x03
    private const val ATTR_TYPE_INT_DEC = 0x10
    private const val ATTR_TYPE_INT_HEX = 0x11
    private const val ATTR_TYPE_INT_BOOLEAN = 0x12

    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

    // Standard Android framework attribute resource IDs (sorted ascending)
    private const val RES_ID_LABEL = 0x01010001
    private const val RES_ID_ICON = 0x01010002
    private const val RES_ID_NAME = 0x01010003
    private const val RES_ID_EXPORTED = 0x01010010
    private const val RES_ID_SCREEN_ORIENTATION = 0x0101001e
    private const val RES_ID_CONFIG_CHANGES = 0x0101001f
    private const val RES_ID_MIN_SDK = 0x0101020c
    private const val RES_ID_VERSION_CODE = 0x0101021b
    private const val RES_ID_VERSION_NAME = 0x0101021c
    private const val RES_ID_TARGET_SDK = 0x01010270
    private const val RES_ID_HARDWARE_ACCEL = 0x010102d3
    private const val RES_ID_CLEARTEXT_TRAFFIC = 0x010104ec
    private const val RES_ID_ROUND_ICON = 0x0101052c
    private const val RES_ID_COMPILE_SDK = 0x01010572
    private const val RES_ID_COMPILE_SDK_CODENAME = 0x01010573

    private const val RES_MIPMAP_IC_LAUNCHER = 0x7f020000
    private const val RES_MIPMAP_IC_LAUNCHER_ROUND = 0x7f020001

    data class ManifestInfo(
        val packageName: String,
        val appName: String,
        val versionName: String,
        val versionCode: Int,
        val minSdk: Int,
        val targetSdk: Int,
        val screenOrientation: String,
        val permissions: List<String>,
        val activityClassName: String = "com.zenix.runtime.WebAppActivity",
        val includeIconRef: Boolean = true
    )

    fun encodeManifest(info: ManifestInfo): ByteArray {
        val strings = mutableListOf<String>()
        val resIds = mutableListOf<Int>()

        fun intern(s: String, resId: Int? = null): Int {
            val existing = strings.indexOf(s)
            if (existing >= 0) return existing
            val idx = strings.size
            strings.add(s)
            if (resId != null) {
                while (resIds.size < idx) resIds.add(0)
                resIds.add(resId)
            }
            return idx
        }

        // Intern resource-backed attribute names first in ascending order
        val attrLabel = intern("label", RES_ID_LABEL)
        val attrIcon = intern("icon", RES_ID_ICON)
        val attrName = intern("name", RES_ID_NAME)
        val attrExported = intern("exported", RES_ID_EXPORTED)
        val attrScreenOrientation = intern("screenOrientation", RES_ID_SCREEN_ORIENTATION)
        val attrConfigChanges = intern("configChanges", RES_ID_CONFIG_CHANGES)
        val attrMinSdk = intern("minSdkVersion", RES_ID_MIN_SDK)
        val attrVersionCode = intern("versionCode", RES_ID_VERSION_CODE)
        val attrVersionName = intern("versionName", RES_ID_VERSION_NAME)
        val attrTargetSdk = intern("targetSdkVersion", RES_ID_TARGET_SDK)
        val attrHardwareAccel = intern("hardwareAccelerated", RES_ID_HARDWARE_ACCEL)
        val attrCleartext = intern("usesCleartextTraffic", RES_ID_CLEARTEXT_TRAFFIC)
        val attrRoundIcon = intern("roundIcon", RES_ID_ROUND_ICON)
        val attrCompileSdk = intern("compileSdkVersion", RES_ID_COMPILE_SDK)
        val attrCompileSdkCodename = intern("compileSdkVersionCodename", RES_ID_COMPILE_SDK_CODENAME)

        // Structural & value strings
        val sAndroid = intern("android")
        val sAndroidNs = intern(ANDROID_NS)
        val sManifest = intern("manifest")
        val sPackage = intern("package")
        val sPackageVal = intern(info.packageName)
        val sVersionNameVal = intern(info.versionName)
        val sCompileSdkCodenameVal = intern("14")
        val sUsesSdk = intern("uses-sdk")
        val sUsesPermission = intern("uses-permission")
        val permIndices = info.permissions.map { intern(it) }
        val sApplication = intern("application")
        val sAppNameVal = intern(info.appName)
        val sActivity = intern("activity")
        val sMainActivity = intern(info.activityClassName)
        val sIntentFilter = intern("intent-filter")
        val sAction = intern("action")
        val sActionMain = intern("android.intent.action.MAIN")
        val sCategory = intern("category")
        val sCategoryLauncher = intern("android.intent.category.LAUNCHER")

        val orientationInt = when (info.screenOrientation.lowercase()) {
            "landscape" -> 0
            "portrait" -> 1
            else -> -1 // unspecified
        }

        val body = ByteArrayOutputStream()

        fun writeStartNamespace(prefix: Int, uri: Int) {
            val buf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            buf.putInt(CHUNK_START_NAMESPACE)
            buf.putInt(24)
            buf.putInt(1)
            buf.putInt(-1)
            buf.putInt(prefix)
            buf.putInt(uri)
            body.write(buf.array())
        }

        fun writeEndNamespace(prefix: Int, uri: Int) {
            val buf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            buf.putInt(CHUNK_END_NAMESPACE)
            buf.putInt(24)
            buf.putInt(1)
            buf.putInt(-1)
            buf.putInt(prefix)
            buf.putInt(uri)
            body.write(buf.array())
        }

        data class AxmlAttr(
            val ns: Int,
            val name: Int,
            val rawValue: Int,
            val type: Int,
            val data: Int
        )

        fun writeStartTag(nameIdx: Int, attrs: List<AxmlAttr>) {
            val size = 36 + attrs.size * 20
            val buf = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
            buf.putInt(CHUNK_START_TAG)
            buf.putInt(size)
            buf.putInt(1)
            buf.putInt(-1)
            buf.putInt(-1)
            buf.putInt(nameIdx)
            buf.putShort(0x0014)
            buf.putShort(0x0014)
            buf.putShort(attrs.size.toShort())
            buf.putShort(0)
            buf.putShort(0)
            buf.putShort(0)
            for (a in attrs) {
                buf.putInt(a.ns)
                buf.putInt(a.name)
                buf.putInt(a.rawValue)
                buf.putShort(8)
                buf.put(0)
                buf.put(a.type.toByte())
                buf.putInt(a.data)
            }
            body.write(buf.array())
        }

        fun writeEndTag(nameIdx: Int) {
            val buf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            buf.putInt(CHUNK_END_TAG)
            buf.putInt(24)
            buf.putInt(1)
            buf.putInt(-1)
            buf.putInt(-1)
            buf.putInt(nameIdx)
            body.write(buf.array())
        }

        writeStartNamespace(sAndroid, sAndroidNs)

        // <manifest> attributes sorted by resId ascending, then non-res attributes
        writeStartTag(
            sManifest,
            listOf(
                AxmlAttr(sAndroidNs, attrVersionCode, -1, ATTR_TYPE_INT_DEC, info.versionCode),
                AxmlAttr(sAndroidNs, attrVersionName, sVersionNameVal, ATTR_TYPE_STRING, sVersionNameVal),
                AxmlAttr(sAndroidNs, attrCompileSdk, -1, ATTR_TYPE_INT_DEC, info.targetSdk),
                AxmlAttr(sAndroidNs, attrCompileSdkCodename, sCompileSdkCodenameVal, ATTR_TYPE_STRING, sCompileSdkCodenameVal),
                AxmlAttr(-1, sPackage, sPackageVal, ATTR_TYPE_STRING, sPackageVal)
            )
        )

        writeStartTag(
            sUsesSdk,
            listOf(
                AxmlAttr(sAndroidNs, attrMinSdk, -1, ATTR_TYPE_INT_DEC, info.minSdk),
                AxmlAttr(sAndroidNs, attrTargetSdk, -1, ATTR_TYPE_INT_DEC, info.targetSdk)
            )
        )
        writeEndTag(sUsesSdk)

        for (pIdx in permIndices) {
            writeStartTag(
                sUsesPermission,
                listOf(AxmlAttr(sAndroidNs, attrName, pIdx, ATTR_TYPE_STRING, pIdx))
            )
            writeEndTag(sUsesPermission)
        }

        val appAttrs = mutableListOf(
            AxmlAttr(sAndroidNs, attrLabel, sAppNameVal, ATTR_TYPE_STRING, sAppNameVal)
        )
        if (info.includeIconRef) {
            appAttrs.add(AxmlAttr(sAndroidNs, attrIcon, -1, ATTR_TYPE_REFERENCE, RES_MIPMAP_IC_LAUNCHER))
        }
        appAttrs.add(AxmlAttr(sAndroidNs, attrHardwareAccel, -1, ATTR_TYPE_INT_BOOLEAN, -1))
        appAttrs.add(AxmlAttr(sAndroidNs, attrCleartext, -1, ATTR_TYPE_INT_BOOLEAN, -1))
        if (info.includeIconRef) {
            appAttrs.add(AxmlAttr(sAndroidNs, attrRoundIcon, -1, ATTR_TYPE_REFERENCE, RES_MIPMAP_IC_LAUNCHER_ROUND))
        }
        writeStartTag(sApplication, appAttrs)

        writeStartTag(
            sActivity,
            listOf(
                AxmlAttr(sAndroidNs, attrLabel, sAppNameVal, ATTR_TYPE_STRING, sAppNameVal),
                AxmlAttr(sAndroidNs, attrName, sMainActivity, ATTR_TYPE_STRING, sMainActivity),
                AxmlAttr(sAndroidNs, attrExported, -1, ATTR_TYPE_INT_BOOLEAN, -1),
                AxmlAttr(sAndroidNs, attrScreenOrientation, -1, ATTR_TYPE_INT_DEC, orientationInt),
                AxmlAttr(sAndroidNs, attrConfigChanges, -1, ATTR_TYPE_INT_HEX, 0x04a0)
            )
        )

        writeStartTag(sIntentFilter, emptyList())
        writeStartTag(
            sAction,
            listOf(AxmlAttr(sAndroidNs, attrName, sActionMain, ATTR_TYPE_STRING, sActionMain))
        )
        writeEndTag(sAction)
        writeStartTag(
            sCategory,
            listOf(AxmlAttr(sAndroidNs, attrName, sCategoryLauncher, ATTR_TYPE_STRING, sCategoryLauncher))
        )
        writeEndTag(sCategory)
        writeEndTag(sIntentFilter)

        writeEndTag(sActivity)
        writeEndTag(sApplication)
        writeEndTag(sManifest)
        writeEndNamespace(sAndroid, sAndroidNs)

        val stringPoolChunk = buildStringPoolChunk(strings)
        val resIdChunk = buildResourceIdChunk(resIds)
        val bodyBytes = body.toByteArray()

        val totalSize = 8 + stringPoolChunk.size + resIdChunk.size + bodyBytes.size
        val out = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(CHUNK_AXML_FILE)
        out.putInt(totalSize)
        out.put(stringPoolChunk)
        out.put(resIdChunk)
        out.put(bodyBytes)
        return out.array()
    }

    private fun buildStringPoolChunk(strings: List<String>): ByteArray {
        val stringData = ByteArrayOutputStream()
        val offsets = IntArray(strings.size)
        for ((i, s) in strings.withIndex()) {
            offsets[i] = stringData.size()
            val utf8 = s.toByteArray(StandardCharsets.UTF_8)
            writeLen(stringData, s.length)
            writeLen(stringData, utf8.size)
            stringData.write(utf8)
            stringData.write(0)
        }
        while (stringData.size() % 4 != 0) {
            stringData.write(0)
        }
        val headerSize = 28
        val offsetsSize = strings.size * 4
        val stringsStart = headerSize + offsetsSize
        val totalSize = stringsStart + stringData.size()

        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(CHUNK_STRING_POOL)
        buf.putInt(totalSize)
        buf.putInt(strings.size)
        buf.putInt(0)
        buf.putInt(0x00000100)
        buf.putInt(stringsStart)
        buf.putInt(0)
        for (off in offsets) buf.putInt(off)
        buf.put(stringData.toByteArray())
        return buf.array()
    }

    private fun writeLen(out: ByteArrayOutputStream, len: Int) {
        if (len > 0x7F) {
            out.write(((len ushr 8) and 0x7F) or 0x80)
            out.write(len and 0xFF)
        } else {
            out.write(len and 0x7F)
        }
    }

    private fun buildResourceIdChunk(resIds: List<Int>): ByteArray {
        val size = 8 + resIds.size * 4
        val buf = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(CHUNK_RESOURCE_IDS)
        buf.putInt(size)
        for (id in resIds) buf.putInt(id)
        return buf.array()
    }

    fun decodeManifest(bytes: ByteArray): ManifestInfo? {
        if (bytes.size < 8) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val fileType = buf.getInt(0)
        if (fileType != CHUNK_AXML_FILE) {
            return parsePlainTextXml(String(bytes, StandardCharsets.UTF_8))
        }

        val strings = mutableListOf<String>()
        var packageName = "unknown.package"
        var appName = "Unknown App"
        var versionName = "1.0.0"
        var versionCode = 1
        var minSdk = 24
        var targetSdk = 34
        var screenOrientation = "unspecified"
        val permissions = mutableListOf<String>()

        var offset = 8
        while (offset + 8 <= bytes.size) {
            val chunkType = buf.getInt(offset)
            val chunkSize = buf.getInt(offset + 4)
            if (chunkSize < 8 || offset + chunkSize > bytes.size) break

            when (chunkType) {
                CHUNK_STRING_POOL -> {
                    strings.clear()
                    strings.addAll(parseStringPool(bytes, offset, chunkSize))
                }
                CHUNK_START_TAG -> {
                    val tagNameIdx = buf.getInt(offset + 20)
                    val tagName = strings.getOrNull(tagNameIdx) ?: ""
                    val attrStart = buf.getShort(offset + 24).toInt() and 0xFFFF
                    val attrSize = buf.getShort(offset + 26).toInt() and 0xFFFF
                    val attrCount = buf.getShort(offset + 28).toInt() and 0xFFFF
                    var attrOffset = offset + 16 + attrStart
                    for (i in 0 until attrCount) {
                        if (attrOffset + 20 > offset + chunkSize) break
                        val attrNameIdx = buf.getInt(attrOffset + 4)
                        val rawValIdx = buf.getInt(attrOffset + 8)
                        val valType = bytes[attrOffset + 15].toInt() and 0xFF
                        val valData = buf.getInt(attrOffset + 16)
                        val attrName = strings.getOrNull(attrNameIdx) ?: ""
                        val strVal = when {
                            valType == ATTR_TYPE_STRING -> strings.getOrNull(valData)
                            rawValIdx >= 0 -> strings.getOrNull(rawValIdx)
                            else -> null
                        }

                        when (tagName) {
                            "manifest" -> when (attrName) {
                                "package" -> if (strVal != null) packageName = strVal
                                "versionName" -> if (strVal != null) versionName = strVal
                                "versionCode" -> versionCode = valData
                            }
                            "uses-sdk" -> when (attrName) {
                                "minSdkVersion" -> minSdk = if (valType in 0x10..0x1f) valData else strVal?.toIntOrNull() ?: minSdk
                                "targetSdkVersion" -> targetSdk = if (valType in 0x10..0x1f) valData else strVal?.toIntOrNull() ?: targetSdk
                            }
                            "uses-permission" -> if (attrName == "name" && strVal != null) {
                                permissions.add(strVal)
                            }
                            "application" -> if (attrName == "label" && strVal != null) {
                                appName = strVal
                            }
                            "activity" -> if (attrName == "screenOrientation") {
                                screenOrientation = when {
                                    valType == ATTR_TYPE_INT_DEC -> when (valData) {
                                        0 -> "landscape"
                                        1 -> "portrait"
                                        else -> "unspecified"
                                    }
                                    strVal != null -> strVal
                                    else -> screenOrientation
                                }
                            }
                        }
                        attrOffset += if (attrSize > 0) attrSize else 20
                    }
                }
            }
            offset += chunkSize
        }

        return ManifestInfo(
            packageName = packageName,
            appName = appName,
            versionName = versionName,
            versionCode = versionCode,
            minSdk = minSdk,
            targetSdk = targetSdk,
            screenOrientation = screenOrientation,
            permissions = permissions.distinct()
        )
    }

    private fun parseStringPool(bytes: ByteArray, chunkOffset: Int, chunkSize: Int): List<String> {
        if (chunkSize < 28) return emptyList()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val stringCount = buf.getInt(chunkOffset + 8)
        val flags = buf.getInt(chunkOffset + 16)
        val isUtf8 = (flags and 0x00000100) != 0
        val stringsStart = buf.getInt(chunkOffset + 20)
        val base = chunkOffset + stringsStart
        val result = ArrayList<String>(stringCount)

        for (i in 0 until stringCount) {
            val offsetPos = chunkOffset + 28 + i * 4
            if (offsetPos + 4 > chunkOffset + chunkSize) break
            val strOffset = base + buf.getInt(offsetPos)
            if (strOffset < base || strOffset >= chunkOffset + chunkSize) {
                result.add("")
                continue
            }
            if (isUtf8) {
                var p = strOffset
                if (p < bytes.size && (bytes[p].toInt() and 0x80) != 0) p += 2 else p += 1
                val byteLen = if (p < bytes.size && (bytes[p].toInt() and 0x80) != 0) {
                    val v = ((bytes[p].toInt() and 0x7F) shl 8) or (bytes[p + 1].toInt() and 0xFF)
                    p += 2
                    v
                } else if (p < bytes.size) {
                    val v = bytes[p].toInt() and 0x7F
                    p += 1
                    v
                } else 0
                val safeLen = byteLen.coerceIn(0, (bytes.size - p).coerceAtLeast(0))
                result.add(String(bytes, p, safeLen, StandardCharsets.UTF_8))
            } else {
                var p = strOffset
                if (p + 2 > bytes.size) {
                    result.add("")
                    continue
                }
                val first = (bytes[p].toInt() and 0xFF) or ((bytes[p + 1].toInt() and 0xFF) shl 8)
                val charLen = if ((first and 0x8000) != 0 && p + 4 <= bytes.size) {
                    val second = (bytes[p + 2].toInt() and 0xFF) or ((bytes[p + 3].toInt() and 0xFF) shl 8)
                    p += 4
                    ((first and 0x7FFF) shl 16) or second
                } else {
                    p += 2
                    first
                }
                val byteLen = (charLen * 2).coerceIn(0, (bytes.size - p).coerceAtLeast(0))
                result.add(String(bytes, p, byteLen, StandardCharsets.UTF_16LE))
            }
        }
        return result
    }

    private fun parsePlainTextXml(xml: String): ManifestInfo? {
        if (!xml.contains("<manifest")) return null
        val pkg = Regex("""package="([^"]+)"""").find(xml)?.groupValues?.getOrNull(1) ?: "unknown"
        val verName = Regex("""android:versionName="([^"]+)"""").find(xml)?.groupValues?.getOrNull(1) ?: "1.0.0"
        val verCode = Regex("""android:versionCode="(\d+)"""").find(xml)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1
        val label = Regex("""android:label="([^"]+)"""").find(xml)?.groupValues?.getOrNull(1) ?: pkg
        return ManifestInfo(pkg, label, verName, verCode, 24, 34, "unspecified", emptyList())
    }
}
