package com.example.core

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object CryptoProto {

    private val random = SecureRandom()
    private val layoutCache = ConcurrentHashMap<String, Pair<IntArray, IntArray>>()

    val CRC7_TABLE = intArrayOf(
        0, 9, 18, 27, 36, 45, 54, 63, 72, 65, 90, 83, 108, 101, 126, 119,
        25, 16, 11, 2, 61, 52, 47, 38, 81, 88, 67, 74, 117, 124, 103, 110,
        50, 59, 32, 41, 22, 31, 4, 13, 122, 115, 104, 97, 94, 87, 76, 69,
        43, 34, 57, 48, 15, 6, 29, 20, 99, 106, 113, 120, 71, 78, 85, 92,
        100, 109, 118, 127, 64, 73, 82, 91, 44, 37, 62, 55, 8, 1, 26, 19,
        125, 116, 111, 102, 89, 80, 75, 66, 53, 60, 39, 46, 17, 24, 3, 10,
        86, 95, 68, 77, 114, 123, 96, 105, 30, 23, 12, 5, 58, 51, 40, 33,
        79, 70, 93, 84, 107, 98, 121, 112, 7, 14, 21, 28, 35, 42, 49, 56,
        65, 72, 83, 90, 101, 108, 119, 126, 9, 0, 27, 18, 45, 36, 63, 54,
        88, 81, 74, 67, 124, 117, 110, 103, 16, 25, 2, 11, 52, 61, 38, 47,
        115, 122, 97, 104, 87, 94, 69, 76, 59, 50, 41, 32, 31, 22, 13, 4,
        106, 99, 120, 113, 78, 71, 92, 85, 34, 43, 48, 57, 6, 15, 20, 29,
        37, 44, 55, 62, 1, 8, 19, 26, 109, 100, 127, 118, 73, 64, 91, 82,
        60, 53, 46, 39, 24, 17, 10, 3, 116, 125, 102, 111, 80, 89, 66, 75,
        23, 30, 5, 12, 51, 58, 33, 40, 95, 86, 77, 68, 123, 114, 105, 96,
        14, 7, 28, 21, 42, 35, 56, 49, 70, 79, 84, 93, 98, 107, 112, 121
    )

    private const val TEA_DELTA = 2654435769L // 0x9E3779B9
    private const val TEA_ROUNDS = 16
    private val FIELD_SIZES = intArrayOf(1, 2, 2, 1, 2)
    private val FIELD_NAMES = arrayOf("sendOption", "cmd", "orderId", "flags", "length")

    fun ByteArray.toHex(): String {
        val hexChars = "0123456789abcdef"
        val sb = StringBuilder(size * 2)
        for (b in this) {
            val v = b.toInt() and 0xFF
            sb.append(hexChars[v ushr 4])
            sb.append(hexChars[v and 0x0F])
        }
        return sb.toString()
    }

    fun String.hexToBytes(): ByteArray {
        val clean = this.replace(" ", "").trim()
        val usableLen = clean.length - (clean.length and 1)
        if (usableLen <= 0) return ByteArray(0)
        val out = ByteArray(usableLen / 2)
        var i = 0
        var outPos = 0
        while (i < usableLen) {
            val hi = Character.digit(clean[i], 16)
            val lo = Character.digit(clean[i + 1], 16)
            if (hi >= 0 && lo >= 0) {
                out[outPos++] = ((hi shl 4) or lo).toByte()
            }
            i += 2
        }
        return if (outPos == out.size) out else out.copyOf(outPos)
    }

    fun aesEncrypt(
        plain: ByteArray,
        key: ByteArray = Constants.AES_KEY,
        iv: ByteArray = Constants.AES_IV
    ): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(plain)
    }

    fun aesDecryptOrNull(
        cipherBytes: ByteArray,
        key: ByteArray = Constants.AES_KEY,
        iv: ByteArray = Constants.AES_IV
    ): ByteArray? {
        if (cipherBytes.isEmpty() || cipherBytes.size % 16 != 0) return null
        return try {
            val cipher = Cipher.getInstance("AES/CBC/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
            val pt = cipher.doFinal(cipherBytes)
            if (pt.isEmpty()) return null
            val pl = pt[pt.size - 1].toInt() and 0xFF
            if (pl in 1..16 && pl <= pt.size && (pt.size - pl until pt.size).all { (pt[it].toInt() and 0xFF) == pl }) {
                pt.copyOfRange(0, pt.size - pl)
            } else {
                pt
            }
        } catch (_: Exception) {
            null
        }
    }

    fun hmacSha256Hex(key: ByteArray, message: ByteArray): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(message).toHex()
    }

    fun ulebEncode(value: Long): ByteArray {
        var n = value
        val buf = ByteArray(10)
        var pos = 0
        while (true) {
            val b = (n and 0x7FL).toInt()
            n = n ushr 7
            if (n != 0L) {
                buf[pos++] = (b or 0x80).toByte()
            } else {
                buf[pos++] = b.toByte()
                break
            }
        }
        return buf.copyOf(pos)
    }

    fun encodeVarintSigned(value: Long): ByteArray = ulebEncode(value)

    fun hasSsanZig(n: Long): ByteArray = ulebEncode(n shl 1)

    fun zigzagEncode(n: Long): ByteArray {
        val z = (n shl 1) xor (n shr 63)
        return ulebEncode(z)
    }

    fun zigzagDecode(n: Long): Long = (n ushr 1) xor -(n and 1L)

    fun readVarint(data: ByteArray, startOffset: Int): Pair<Long, Int>? {
        var r = 0L
        var s = 0
        var off = startOffset
        while (off < data.size) {
            val b = data[off++].toInt() and 0xFF
            r = r or ((b.toLong() and 0x7FL) shl s)
            if ((b and 0x80) == 0) {
                return r to off
            }
            s += 7
            if (s > 63) return null
        }
        return null
    }

    fun readVarints(buf: ByteArray): List<Long> {
        val out = ArrayList<Long>()
        var off = 0
        while (off < buf.size) {
            val pair = readVarint(buf, off) ?: break
            out.add(pair.first)
            off = pair.second
        }
        return out
    }

    fun floatToU32(f: Float): Int = java.lang.Float.floatToRawIntBits(f + 0.0f)

    // --- Protobuf Encoder / Decoder ---

    fun createProto(fields: Map<Int, Any?>): ByteArray {
        val out = ByteArrayOutputStream()
        for ((fn, value) in fields) {
            if (value == null) continue
            writeProtoField(out, fn, value)
        }
        return out.toByteArray()
    }

    @Suppress("UNCHECKED_CAST")
    private fun writeProtoField(out: ByteArrayOutputStream, fn: Int, value: Any) {
        when (value) {
            is Map<*, *> -> {
                val nested = createProto(value as Map<Int, Any?>)
                out.write(ulebEncode(((fn shl 3) or 2).toLong()))
                out.write(ulebEncode(nested.size.toLong()))
                out.write(nested)
            }
            is List<*> -> {
                for (item in value) {
                    if (item != null) writeProtoField(out, fn, item)
                }
            }
            is Boolean -> {
                out.write(ulebEncode(((fn shl 3) or 0).toLong()))
                out.write(ulebEncode(if (value) 1L else 0L))
            }
            is Int -> {
                out.write(ulebEncode(((fn shl 3) or 0).toLong()))
                out.write(ulebEncode(value.toLong()))
            }
            is Long -> {
                out.write(ulebEncode(((fn shl 3) or 0).toLong()))
                out.write(ulebEncode(value))
            }
            is String -> {
                val b = value.toByteArray(Charsets.UTF_8)
                out.write(ulebEncode(((fn shl 3) or 2).toLong()))
                out.write(ulebEncode(b.size.toLong()))
                out.write(b)
            }
            is ByteArray -> {
                out.write(ulebEncode(((fn shl 3) or 2).toLong()))
                out.write(ulebEncode(value.size.toLong()))
                out.write(value)
            }
        }
    }

    sealed interface RawField {
        data class Varint(val value: Long) : RawField
        data class Bytes(val value: ByteArray) : RawField
        data class Fixed32(val value: ByteArray) : RawField
        data class Fixed64(val value: ByteArray) : RawField
    }

    fun decodeRawFieldsMulti(data: ByteArray): Map<Int, List<RawField>> {
        val out = LinkedHashMap<Int, MutableList<RawField>>()
        var off = 0
        val n = data.size
        while (off < n) {
            val hPair = readVarint(data, off) ?: break
            val header = hPair.first
            off = hPair.second
            if (header == 0L) break
            val fn = (header ushr 3).toInt()
            val wt = (header and 7L).toInt()
            val field: RawField = when (wt) {
                0 -> {
                    val vPair = readVarint(data, off) ?: return out
                    off = vPair.second
                    RawField.Varint(vPair.first)
                }
                2 -> {
                    val lPair = readVarint(data, off) ?: return out
                    val ln = lPair.first.toInt()
                    off = lPair.second
                    if (ln < 0 || off + ln > n) return out
                    val b = data.copyOfRange(off, off + ln)
                    off += ln
                    RawField.Bytes(b)
                }
                5 -> {
                    if (off + 4 > n) return out
                    val b = data.copyOfRange(off, off + 4)
                    off += 4
                    RawField.Fixed32(b)
                }
                1 -> {
                    if (off + 8 > n) return out
                    val b = data.copyOfRange(off, off + 8)
                    off += 8
                    RawField.Fixed64(b)
                }
                else -> return out
            }
            out.getOrPut(fn) { ArrayList() }.add(field)
        }
        return out
    }

    fun decodeProtoRecursive(data: ByteArray): Map<Int, Any> {
        val out = LinkedHashMap<Int, Any>()
        val raw = decodeRawFieldsMulti(data)
        for ((fn, list) in raw) {
            val first = list.firstOrNull() ?: continue
            when (first) {
                is RawField.Varint -> out[fn] = first.value
                is RawField.Bytes -> {
                    val bytes = first.value
                    if (bytes.isEmpty()) {
                        out[fn] = ""
                    } else {
                        val str = bytes.toString(Charsets.UTF_8)
                        val isPrintable = str.all { ch ->
                            ch == '\n' || ch == '\r' || ch == '\t' || (ch.code in 0x20..0x7E) || ch.code >= 0xA0
                        }
                        if (isPrintable && bytes.toString(Charsets.UTF_8).toByteArray(Charsets.UTF_8).contentEquals(bytes)) {
                            out[fn] = str
                        } else {
                            val nested = decodeProtoRecursive(bytes)
                            out[fn] = if (nested.isNotEmpty()) nested else bytes
                        }
                    }
                }
                else -> {}
            }
        }
        return out
    }

    fun getFirstVarint(map: Map<Int, List<RawField>>, fn: Int): Long? =
        (map[fn]?.firstOrNull() as? RawField.Varint)?.value

    fun getFirstBytes(map: Map<Int, List<RawField>>, fn: Int): ByteArray? =
        (map[fn]?.firstOrNull() as? RawField.Bytes)?.value

    fun getFirstString(map: Map<Int, List<RawField>>, fn: Int): String? =
        getFirstBytes(map, fn)?.toString(Charsets.UTF_8)

    // --- Game Gateway & Squad Packet Builders ---

    fun createPacket(plainHex: String, prefix: String, key: ByteArray, iv: ByteArray): ByteArray {
        val encryptedHex = aesEncrypt(plainHex.hexToBytes(), key, iv).toHex()
        val byteLen = encryptedHex.length / 2
        var hexLen = byteLen.toString(16)
        if (hexLen.length % 2 != 0) hexLen = "0$hexLen"
        val padLen = (12 - prefix.length - hexLen.length).coerceAtLeast(0)
        return (prefix + "0".repeat(padLen) + hexLen + encryptedHex).hexToBytes()
    }

    private fun decodeCEscapedBytes(escaped: String): ByteArray {
        val out = ByteArrayOutputStream(escaped.length)
        var i = 0
        val n = escaped.length
        while (i < n) {
            val ch = escaped[i]
            if (ch == '\\' && i + 1 < n) {
                val nxt = escaped[i + 1]
                when (nxt) {
                    'x' -> if (i + 3 < n) {
                        val hi = Character.digit(escaped[i + 2], 16)
                        val lo = Character.digit(escaped[i + 3], 16)
                        if (hi >= 0 && lo >= 0) {
                            out.write((hi shl 4) or lo)
                            i += 4
                            continue
                        }
                    }
                    't' -> { out.write('\t'.code); i += 2; continue }
                    'n' -> { out.write('\n'.code); i += 2; continue }
                    'r' -> { out.write('\r'.code); i += 2; continue }
                    '\\' -> { out.write('\\'.code); i += 2; continue }
                    '\'' -> { out.write('\''.code); i += 2; continue }
                    '"' -> { out.write('"'.code); i += 2; continue }
                }
            }
            out.write(ch.code and 0xFF)
            i++
        }
        return out.toByteArray()
    }

    private fun sqPrefix(base: String, region: String): String {
        val reg = region.trim().uppercase()
        return when {
            reg == "ID" || reg == "BD" -> "${base}19"
            reg == "IND" -> "${base}24"
            else -> "${base}15"
        }
    }

    fun createTeamPacket(
        key: ByteArray,
        iv: ByteArray,
        region: String = "BD",
        gameVersion: String = Constants.FALLBACK_CLIENT_VERSION,
        mode: Int = 1,
        matchMode: Int = 1
    ): ByteArray {
        val reg = region.trim().uppercase()
        if (reg == "IND") {
            val indVer = if (gameVersion == Constants.FALLBACK_CLIENT_VERSION) "2.133.21" else gameVersion
            val indFields = mapOf(
                1 to 1,
                2 to mapOf(
                    2 to "01".hexToBytes(),
                    3 to mode,
                    4 to 3,
                    5 to "en",
                    8 to listOf(
                        mapOf(1 to "IDC1", 2 to 221, 3 to reg),
                        mapOf(1 to "IDC2", 2 to 231, 3 to reg),
                        mapOf(1 to "IDC3", 2 to 272, 3 to reg)
                    ),
                    9 to 2,
                    10 to Constants.CREATE_TEAM_10_HEX.hexToBytes(),
                    11 to 1,
                    13 to matchMode,
                    14 to mapOf(
                        1 to "088B823F7EAE48D802010100000000010014000200110002CAD64C0713F8F907467625141100000138e848dc0e748c3f6aa04d81000000ff00000100cacfa16d",
                        2 to 39,
                        3 to decodeCEscapedBytes("""\x7fX[P\x11\x00\x06N\x07QQ\x0c\x01\x05\x06Q\x06PQ\x0c\t\n\x0c\x04\x01\r\x05\x00\x01\x0b\x00\x05\x02\r\x04T\x01V\x02S\x11\x04\x01O|\\GAK\x19\x06\x1e\x04\x19\x10\x08\x03K\x05T\x7ft\x01ZhBc~}gKGtd[yw\x0fw\x0f`y\x03\x7f\x7f\x08\x13\x02E{ZgSwU\x7fO\x7fg~vQTvwOY{Q\\[[VTaF\x0b\x11S_]M\x1ed}\x1fvFB\x04LdkfG\x05AESHYEd\x12K\x7fME\x08o}}[Fk\x1eA\r\x0f\x12\x07\x01IZrM`bEVrL^oU_\tzcA\x19\x07cyAjAwvn\x08\x11\tJF\x02`\x1cRbe\x1ah\x08rAoZ@RC~^K\x1ax\x19ZH@x\x0c\x14\x07NuwPqZKAS|Y\x1d\x08Dsb\x03~N@OrXVQ\x05`}\x0e\x1a\x08K\x02XdCTFIg{B}sUi\x00CD|`oCzm~P|g\x08\x13\x02\x01M\x7fOx{Ee\x05U\x0b\x01Y\x05}HWp_Adj`BQd`]\x06\x0f\x16\x03Oq\x1a\x06Qab\x07vC\x1b\x01_\x05_c\x07PC\x19Z\x03t\x12w\x1cb\x02\x0c\x15\x06IVJ~P@\x7fkp\x07cl\x05Ahhq\x00aEU\x1dFJ\x04~tr\x08\x11\x03\x06NDw\x05\x12P^G|Vz@^egKCB\x04\x05Ix\x01@Y|Np\n\x16\x07MYDFY{__\\t@SC_\x1edtQAT\x7fcF\x19\x0bajD\x04"""),
                        4 to "{_]\\",
                        6 to 12,
                        7 to decodeCEscapedBytes("""\x11db\x02vaR\x17\x1d"""),
                        8 to indVer,
                        9 to 3,
                        10 to 1,
                        11 to decodeCEscapedBytes("""\x03bbSQ6zr1M2nBAtV2KyoVlcl7h0wG5Vf4Veb7Rdr3M42aCJ90Mf9yOnfgp3Q4dkH2h+SWYceZIWBvTsewdYHLs4/BQTLjbak2/7+9XX1hsJJrxVh1ABET+TN6q12DU7mX2DJ9ZbLH8UUfF6w1zqg255EseDe1wzjDM6Vt4mPthYmBRaLD4i1yySLB1osdH2jj5cktEt9O0f6Qpn0GqtrwVi8hMBGyzSxYWO1HAVeSnCQY2SzQ11RIxfmJ0wHhrq05uKhgr/fqIQbWKuNTctx15nAI8wBc+CZnwRg1ZBbGOfBEJCGEt/5DVSJ8i/4TG+2hDbYGgx38ICraQWHGSGcTJKr8/nf27u5kDM50jNRknSbqHkU4NFYgHL8dkAApKucL7+lvGRsdYhnD37tcvevANGxnnmg19Ql35mP2RYU9xGlbJm2w03FlCL/6m3tE3JOi6x6R4FONskAh346zsNMiohR4Dy1hslClH5Dn6PyEwoLeiW6INNQAYxcV0EWA7tTq2Fj7SwA2XUbziijxbsZ6AcWW8tar00z5+hVHEaEljDXA9c3XHWTdKAAIBLJPxigT0tm6o5UvLa4Vi29V5vE3rg7WHnXfBq26lNnMnEVuklaxerxZyu/tmQWen7Qzp+h2YHKTdRMn++Yz3slGAM4OGnU56ELtMnJT6FdqP6PNQb2dIJ5HwylS00T45LTvCA19/QzEJFo=""")
                    ),
                    19 to 329,
                    21 to Constants.CREATE_TEAM_21_HEX.hexToBytes(),
                    24 to Constants.OB55_MAP_RESOURCES,
                    27 to "a_6534489873065906362"
                )
            )
            return createPacket(createProto(indFields).toHex(), sqPrefix("05", reg), key, iv)
        }
        val fields = mapOf(
            1 to 1,
            2 to mapOf(
                2 to "01".hexToBytes(),
                3 to mode,
                4 to 3,
                5 to "en",
                8 to mapOf(1 to "IDC3", 2 to 123, 3 to reg),
                9 to 2,
                10 to Constants.CREATE_TEAM_10_HEX.hexToBytes(),
                11 to 1,
                13 to matchMode,
                14 to mapOf(
                    1 to Constants.CREATE_TEAM_14_1,
                    2 to 478,
                    3 to "7e585d55",
                    4 to "y[Z]",
                    6 to 12,
                    7 to "15686677735a7506101c",
                    8 to gameVersion,
                    9 to 3,
                    10 to 1,
                    11 to "03626253513637754174"
                ),
                19 to 329,
                21 to Constants.CREATE_TEAM_21_HEX.hexToBytes(),
                24 to Constants.OB55_MAP_RESOURCES,
                27 to "a_6534489873065906362"
            )
        )
        return createPacket(createProto(fields).toHex(), sqPrefix("05", reg), key, iv)
    }

    fun teamFreshPacket(accountId: Long, key: ByteArray, iv: ByteArray, region: String = "BD"): ByteArray {
        return createPacket(
            createProto(mapOf(1 to 72, 2 to mapOf(1 to accountId))).toHex(),
            sqPrefix("05", region),
            key,
            iv
        )
    }

    fun invitePlayerInTeamPacket(targetUid: Long, key: ByteArray, iv: ByteArray, region: String = "BD"): ByteArray {
        val reg = region.trim().uppercase()
        return createPacket(
            createProto(mapOf(1 to 2, 2 to mapOf(1 to targetUid, 2 to reg, 4 to 1))).toHex(),
            sqPrefix("05", reg),
            key,
            iv
        )
    }

    fun acceptTeamInvitePacket(
        targetUid: Long,
        groupId: String,
        key: ByteArray,
        iv: ByteArray,
        region: String = "BD",
        gameVersion: String = Constants.FALLBACK_CLIENT_VERSION
    ): ByteArray {
        val reg = region.trim().uppercase()
        if (reg == "IND") {
            val indVer = if (gameVersion == Constants.FALLBACK_CLIENT_VERSION) "2.133.21" else gameVersion.ifBlank { "2.133.21" }
            val indFields = mapOf(
                1 to 4,
                2 to mapOf(
                    1 to targetUid,
                    3 to targetUid,
                    4 to decodeCEscapedBytes("""\x01\x07\t\n\x0b\x12\x19\x1a ')"""),
                    8 to 1,
                    9 to mapOf(
                        1 to "08F9A33B6E779711020427022222000000800003007D002FA91B08810D9B1C44467625140001040c38e848dc0e748c3f6aa04d81000000ff0b0e0702cacfa16d",
                        2 to 321,
                        3 to decodeCEscapedBytes("""\x7fXY]\x12\x03\x03L\x02RR\x0c\x01\x07\x0bR\x05US\t\n\t\x0c\x04\x03\x00\x06\x03\x04\t\x05\x06\x01\r\x04V\x0cU\x01V\x13\x01\x02L|\\ELH\x1a\x03\x1c\x01\x1a\x13\x08\x03I\x08W|q\x03_kAc~\x7fjHDqf^zt\x0fw\rmz\x00z}\r\x10\x01E{XjPtP}J|d~vSYutJ[~R_[[TYbE\x0e\x13V\\^M\x1efp\x1cuC@\x01OgkfE\x08BFVJ\\Fg\x12K}@F\x0bj\x7fxXEk\x1eC\x00\x0c\x11\x02\x03L|qWCgB~QK@Jw\x01Nb\x02K~~ii\x7fF\x08RZ\x05\x12\nOD\x07c\x1fRbg\x17k\x0bwCjYCRC|SH\x19}\x1b_KCx\x0c\x16\nM\x1dkbSBvCEswS\x00ctk~\x7fpfl\x05zDEif\r\x1a\x08I~hF\\gEGc\\fKE\x07rtgD_Z\x05L~z\x7fY_\r\x10\x01\x01MQ\x7frq\x1cv\x04\x04I|\x1aGKUkQ\t^cgzgGb\x03\x07\r\x13\x00Lq\x1a\x04\\ba\x02tF\x18\x02_\x05]n\x04SF\x1b_\x00w\x12w\x1eo\x01\x0f\x10\x04LUI~PBrhs\x02ai\x06Bhhs\rbFP\x1fCI\x07~tp\x05\x12\x00\x03LAt\x06\x12P\\J\x7fU\x7fB[fdKC@\t\x06J}\x03EZ\x7fNp\x08\x1b\x04N\\FCZx__^yCPF]\x1bgwQAVr`E\x1c\tdiG\x04"""),
                        4 to "~\\^\\",
                        6 to 12,
                        7 to decodeCEscapedBytes("""\x1cgPjwR\x05\x14\x1d"""),
                        8 to indVer,
                        9 to 3,
                        10 to 1,
                        11 to decodeCEscapedBytes("""\x03bbSQ6/nmEPfGAtV2KyoVlS7sx/7cAiIKre/M7Czc4CEaJINElctqfPSSjinULgPV1HU2kqxQ1e1ouLlVeOROgQUtzb5vaxFcPTh8HAcpC09us78pfa4RfRD2o2dOa/4F12Gq0yoN2kFEtCeorik/ekoFaJeFKe4BG8xeo89BB85UX4jCSzWtYvL3SCKTknJWlrsV12bYdv47BFSf/P3ViTVSQ+FFlcZHemFvC1vApoBY55XFLuZ5sE10Cnhc4BDyoRPxh3aAyUqbzV3xWGZTfiAnT2Kq6pIxPpXQjvVBoorKZZh/lFmVlu/grZIH/smIvVOS2F5raSznzMsZZbnuDqfvPAh28+YXFLWhVA2SSgpIuFGBayaQvSJfkP36cDpu5zJe4FvNBtjleDIPwyrZmt9waLpKmSarfdIJaoPyAEXERWc29j3iDtOWJ9GtACXOFG7aRZbSN7RI2DLZvTG3FeY2ZizAPGUHpUMc4ymMlAzLGSYFp8oro4eYfChXjjlEaCi4FnmCkO3a3iXB45FTxXR+nxU0RErieOiFb6DYWUn4QBWtR5I7g7GXQ/hcN/K14h7o6reiZtEF/BZfNAHfqrpFr3MfLslhd/lC+zvAQq2wgUi7YOuDxanPfFVmvYPX/7f7uNrWzJsFz+A+KkGmWZ44WWKH0KSQXe1GKSJyB1QqkRa6kCbsR50aCL/wOKchH6g=""")
                    ),
                    10 to groupId,
                    11 to listOf(
                        mapOf(1 to "IDC1", 2 to 46, 3 to reg),
                        mapOf(1 to "IDC2", 2 to 61, 3 to reg),
                        mapOf(1 to "IDC3", 2 to 89, 3 to reg)
                    ),
                    13 to "en",
                    16 to Constants.CREATE_TEAM_21_HEX.hexToBytes(),
                    20 to Constants.OB55_MAP_RESOURCES,
                    23 to "a_6534489873065906362",
                    24 to "https://dl-sg-production.freefiremobile.com/D5A73B5E05EC88BB7181_7104104913_107_1767710870_0",
                    27 to mapOf(1 to 2, 2 to 4)
                )
            )
            return createPacket(createProto(indFields).toHex(), sqPrefix("05", reg), key, iv)
        }
        val fields = mapOf(
            1 to 4,
            2 to mapOf(
                1 to targetUid,
                3 to targetUid,
                4 to Constants.ACCEPT_INVITE_4_HEX.hexToBytes(),
                8 to 1,
                9 to mapOf(
                    1 to Constants.ACCEPT_INVITE_9_1,
                    2 to 235,
                    3 to mapOf(14 to 80, 11 to 86),
                    4 to "{Y\\R",
                    6 to 13,
                    7 to mapOf(2 to 4),
                    8 to gameVersion.ifBlank { Constants.FALLBACK_CLIENT_VERSION },
                    9 to 2,
                    10 to 1,
                    11 to "0362625351"
                ),
                10 to groupId,
                11 to mapOf(1 to "IDC3", 2 to 107, 3 to reg),
                13 to "en",
                16 to "374f5219",
                20 to mapOf(1 to 21),
                23 to "a_6534489873065906362",
                24 to Constants.ACCEPT_INVITE_24_URL,
                27 to mapOf(1 to 2, 2 to 4)
            )
        )
        return createPacket(createProto(fields).toHex(), sqPrefix("05", reg), key, iv)
    }

    fun startMatchTeamPacket(
        accountId: Long,
        key: ByteArray,
        iv: ByteArray,
        region: String = "BD",
        mode: Int = 1,
        matchMode: Int = 1
    ): ByteArray {
        val reg = region.trim().uppercase()
        if (reg == "IND") {
            val indFields = mapOf(
                1 to 9,
                2 to mapOf(1 to accountId)
            )
            return createPacket(createProto(indFields).toHex(), sqPrefix("05", reg), key, iv)
        }
        val fields = mapOf(
            1 to 9,
            2 to mapOf(
                1 to accountId,
                3 to mode,
                4 to 3,
                7 to mapOf(1 to "IDC3", 2 to 410, 3 to reg),
                8 to matchMode,
                13 to matchMode,
                14 to matchMode
            )
        )
        return createPacket(createProto(fields).toHex(), sqPrefix("05", reg), key, iv)
    }

    fun readyForGamePacket(uid: Long, key: ByteArray, iv: ByteArray, region: String = "BD"): ByteArray {
        return createPacket(
            createProto(mapOf(1 to 15, 2 to mapOf(1 to uid, 2 to 1))).toHex(),
            sqPrefix("05", region),
            key,
            iv
        )
    }

    fun buildTcpStartupPacket(
        accountId: Long,
        token: String,
        serverTime: Long,
        key: ByteArray,
        iv: ByteArray,
        region: String = "BD",
        typ: String = "OnLine"
    ): String {
        val uidHex = "%016x".format(accountId)
        val tsHex = "%08x".format(serverTime and 0xFFFFFFFFL)
        val encHex = aesEncrypt(token.toByteArray(Charsets.UTF_8), key, iv).toHex()
        val encLenHex = "%08x".format(encHex.length / 2)
        val reg = region.trim().uppercase()
        return if (typ == "OnLine") {
            val pfx = when {
                reg == "ID" || reg == "BD" -> "7219"
                reg == "IND" -> "7724"
                else -> "7215"
            }
            "$pfx$uidHex${tsHex}00000000$encLenHex$encHex"
        } else {
            val pfx = when {
                reg == "ID" || reg == "BD" -> "9219"
                reg == "IND" -> "7724"
                else -> "9215"
            }
            "$pfx$uidHex$tsHex$encLenHex$encHex"
        }
    }

    fun keepAliveBytes(region: String = "BD"): ByteArray {
        val reg = region.trim().uppercase()
        val hex = when {
            reg == "ID" || reg == "BD" -> "0219"
            reg == "IND" -> "0219"
            else -> "0215"
        }
        return hex.hexToBytes()
    }

    fun startGameBattleRoyalePacket(
        region: String,
        clientVersion: String,
        key: ByteArray,
        iv: ByteArray
    ): ByteArray {
        val packet = patchStartMatchProto(Constants.BR_HEX.hexToBytes(), region.uppercase(), clientVersion)
        val encHex = aesEncrypt(packet, key, iv).toHex()
        val plen = encHex.length / 2
        var hl = plen.toString(16)
        if (hl.length % 2 != 0) hl = "0$hl"
        val reg = region.trim().uppercase()
        val pfx = when {
            reg == "BD" || reg == "ID" -> "031900"
            reg == "IND" -> "032400"
            else -> "031500"
        }
        return (pfx + "0".repeat((6 - hl.length).coerceAtLeast(0)) + hl + encHex).hexToBytes()
    }

    private fun patchStartMatchProto(raw: ByteArray, region: String, clientVersion: String): ByteArray {
        // Replaces StartMatch.main.region_list[*].region (field 2->7->3) & client_version.remote_version (field 2->12->8)
        return rewriteProtoLengthFields(raw) { fn, bytes ->
            if (fn == 2) {
                rewriteProtoLengthFields(bytes) { fn2, bytes2 ->
                    when (fn2) {
                        7 -> rewriteProtoLengthFields(bytes2) { fn3, b3 ->
                            if (fn3 == 3) region.toByteArray(Charsets.UTF_8) else b3
                        }
                        12 -> rewriteProtoLengthFields(bytes2) { fn3, b3 ->
                            if (fn3 == 8) clientVersion.toByteArray(Charsets.UTF_8) else b3
                        }
                        else -> bytes2
                    }
                }
            } else bytes
        }
    }

    private fun rewriteProtoLengthFields(data: ByteArray, transform: (Int, ByteArray) -> ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var off = 0
        while (off < data.size) {
            val hPair = readVarint(data, off) ?: return data
            val h = hPair.first
            off = hPair.second
            val fn = (h ushr 3).toInt()
            val wt = (h and 7L).toInt()
            out.write(ulebEncode(h))
            when (wt) {
                0 -> {
                    val vPair = readVarint(data, off) ?: return data
                    off = vPair.second
                    out.write(ulebEncode(vPair.first))
                }
                2 -> {
                    val lPair = readVarint(data, off) ?: return data
                    val ln = lPair.first.toInt()
                    off = lPair.second
                    if (ln < 0 || off + ln > data.size) return data
                    val chunk = data.copyOfRange(off, off + ln)
                    off += ln
                    val updated = transform(fn, chunk)
                    out.write(ulebEncode(updated.size.toLong()))
                    out.write(updated)
                }
                1 -> {
                    if (off + 8 > data.size) return data
                    out.write(data, off, 8)
                    off += 8
                }
                5 -> {
                    if (off + 4 > data.size) return data
                    out.write(data, off, 4)
                    off += 4
                }
                else -> return data
            }
        }
        return out.toByteArray()
    }

    // --- TEA / OICQ / CRC7 / UDP RUDP Framing ---

    fun crc7Buff(crcInit: Int, buf: ByteArray, start: Int = 0, end: Int = buf.size): Int {
        var crc = crcInit and 127
        for (i in start until end) {
            crc = CRC7_TABLE[(((crc shl 1) xor (buf[i].toInt() and 0xFF)) and 0xFF)]
        }
        return crc and 127
    }

    private fun teaKeyParts(keyBytes: ByteArray): LongArray {
        val k = ByteArray(16)
        System.arraycopy(keyBytes, 0, k, 0, minOf(16, keyBytes.size))
        val bb = ByteBuffer.wrap(k).order(ByteOrder.LITTLE_ENDIAN)
        return longArrayOf(
            bb.int.toLong() and 0xFFFFFFFFL,
            bb.int.toLong() and 0xFFFFFFFFL,
            bb.int.toLong() and 0xFFFFFFFFL,
            bb.int.toLong() and 0xFFFFFFFFL
        )
    }

    private fun teaEnc(v0In: Long, v1In: Long, k: LongArray): Pair<Long, Long> {
        var v0 = v0In and 0xFFFFFFFFL
        var v1 = v1In and 0xFFFFFFFFL
        var sum = 0L
        for (i in 0 until TEA_ROUNDS) {
            sum = (sum + TEA_DELTA) and 0xFFFFFFFFL
            v0 = (v0 + ((((v1 shl 4) + k[0]) and 0xFFFFFFFFL) xor ((v1 + sum) and 0xFFFFFFFFL) xor (((v1 ushr 5) + k[1]) and 0xFFFFFFFFL))) and 0xFFFFFFFFL
            v1 = (v1 + ((((v0 shl 4) + k[2]) and 0xFFFFFFFFL) xor ((v0 + sum) and 0xFFFFFFFFL) xor (((v0 ushr 5) + k[3]) and 0xFFFFFFFFL))) and 0xFFFFFFFFL
        }
        return v0 to v1
    }

    private fun teaDec(v0In: Long, v1In: Long, k: LongArray): Pair<Long, Long> {
        var v0 = v0In and 0xFFFFFFFFL
        var v1 = v1In and 0xFFFFFFFFL
        var sum = (TEA_DELTA * TEA_ROUNDS) and 0xFFFFFFFFL
        for (i in 0 until TEA_ROUNDS) {
            v1 = (v1 - ((((v0 shl 4) + k[2]) and 0xFFFFFFFFL) xor ((v0 + sum) and 0xFFFFFFFFL) xor (((v0 ushr 5) + k[3]) and 0xFFFFFFFFL))) and 0xFFFFFFFFL
            v0 = (v0 - ((((v1 shl 4) + k[0]) and 0xFFFFFFFFL) xor ((v1 + sum) and 0xFFFFFFFFL) xor (((v1 ushr 5) + k[1]) and 0xFFFFFFFFL))) and 0xFFFFFFFFL
            sum = (sum - TEA_DELTA) and 0xFFFFFFFFL
        }
        return v0 to v1
    }

    fun buildOicqPadded(content: ByteArray): ByteArray {
        val padLen = (8 - ((content.size + 10) % 8)) % 8
        val out = ByteArray(1 + 2 + padLen + content.size + 7)
        out[0] = padLen.toByte()
        System.arraycopy(content, 0, out, 3 + padLen, content.size)
        return out
    }

    fun oicqUnpad(padded: ByteArray): ByteArray? {
        if (padded.size < 8) return null
        for (i in padded.size - 7 until padded.size) {
            if (padded[i].toInt() != 0) return null
        }
        val padLen = padded[0].toInt() and 7
        val s = 3 + padLen
        val e = padded.size - 7
        return if (s < e) padded.copyOfRange(s, e) else ByteArray(0)
    }

    fun teaCbcEncrypt(padded: ByteArray, keyBytes: ByteArray): ByteArray {
        val k = teaKeyParts(keyBytes)
        val out = ByteArray(padded.size)
        var pc0 = 0L
        var pc1 = 0L
        var pi0 = 0L
        var pi1 = 0L
        var pos = 0
        while (pos < padded.size) {
            val p0 = readLeU32(padded, pos)
            val p1 = readLeU32(padded, pos + 4)
            val x0 = p0 xor pc0
            val x1 = p1 xor pc1
            val (c0, c1) = teaEnc(x0, x1, k)
            val o0 = c0 xor pi0
            val o1 = c1 xor pi1
            writeLeU32(out, pos, o0)
            writeLeU32(out, pos + 4, o1)
            pc0 = o0
            pc1 = o1
            pi0 = x0
            pi1 = x1
            pos += 8
        }
        return out
    }

    fun teaCbcDecrypt(body: ByteArray, keyBytes: ByteArray): ByteArray {
        val k = teaKeyParts(keyBytes)
        val out = ByteArray(body.size)
        var pi0 = 0L
        var pi1 = 0L
        var pc0 = 0L
        var pc1 = 0L
        var pos = 0
        while (pos < body.size) {
            val b0 = readLeU32(body, pos)
            val b1 = readLeU32(body, pos + 4)
            val c0 = b0 xor pi0
            val c1 = b1 xor pi1
            val (v0, v1) = teaDec(c0, c1, k)
            writeLeU32(out, pos, v0 xor pc0)
            writeLeU32(out, pos + 4, v1 xor pc1)
            pc0 = b0
            pc1 = b1
            pi0 = v0
            pi1 = v1
            pos += 8
        }
        return out
    }

    private fun readLeU32(buf: ByteArray, off: Int): Long {
        return (buf[off].toLong() and 0xFFL) or
            ((buf[off + 1].toLong() and 0xFFL) shl 8) or
            ((buf[off + 2].toLong() and 0xFFL) shl 16) or
            ((buf[off + 3].toLong() and 0xFFL) shl 24)
    }

    private fun writeLeU32(buf: ByteArray, off: Int, v: Long) {
        buf[off] = (v and 0xFFL).toByte()
        buf[off + 1] = ((v ushr 8) and 0xFFL).toByte()
        buf[off + 2] = ((v ushr 16) and 0xFFL).toByte()
        buf[off + 3] = ((v ushr 24) and 0xFFL).toByte()
    }

    fun layoutsFromMask(mask: String): Pair<IntArray, IntArray> {
        val key = mask.trim()
        return layoutCache.getOrPut(key) {
            val valid = key.length == 5 && key.all { ch ->
                val d = ch.digitToIntOrNull()
                d != null && d in FIELD_SIZES.indices
            }
            val ru = if (valid) {
                IntArray(5) { i -> key[i].digitToInt() }
            } else {
                intArrayOf(0, 1, 2, 3, 4)
            }
            val nr = ru.filter { it != 2 }.toIntArray()
            ru to nr
        }
    }

    fun encodeHeader(
        layout: IntArray,
        so: Int,
        cmd: Int,
        oid: Int?,
        flags: Int,
        length: Int,
        k: Int,
        v80: Int
    ): ByteArray {
        val buf = ByteArray(10)
        var pos = 0
        for (c in layout) {
            when (c) {
                0 -> buf[pos++] = ((so and 0xFF) xor k).toByte()
                1 -> {
                    val w = (cmd and 0xFFFF) xor v80
                    buf[pos++] = (w and 0xFF).toByte()
                    buf[pos++] = ((w ushr 8) and 0xFF).toByte()
                }
                2 -> {
                    val w = ((oid ?: 0) and 0xFFFF) xor v80
                    buf[pos++] = (w and 0xFF).toByte()
                    buf[pos++] = ((w ushr 8) and 0xFF).toByte()
                }
                3 -> buf[pos++] = ((flags and 0xFF) xor k).toByte()
                4 -> {
                    val w = (length and 0xFFFF) xor v80
                    buf[pos++] = (w and 0xFF).toByte()
                    buf[pos++] = ((w ushr 8) and 0xFF).toByte()
                }
            }
        }
        return buf.copyOf(pos)
    }

    fun svFrame(
        msgKey: Int,
        layout: IntArray,
        so: Int,
        cmd: Int,
        oid: Int?,
        flags: Int,
        content: ByteArray,
        key: ByteArray,
        encrypted: Boolean = true
    ): ByteArray {
        val body = if (encrypted) teaCbcEncrypt(buildOicqPadded(content), key) else content
        val k = key.firstOrNull()?.toInt()?.and(0xFF) ?: 10
        val v80 = ((k shl 8) or k) and 0xFFFF
        val hdr = encodeHeader(layout, so, cmd, oid, flags, body.size, k, v80)
        val pkt = ByteArray(2 + hdr.size + body.size)
        pkt[0] = (msgKey and 0xFF).toByte()
        System.arraycopy(hdr, 0, pkt, 2, hdr.size)
        System.arraycopy(body, 0, pkt, 2 + hdr.size, body.size)
        pkt[1] = (crc7Buff(0, pkt, 2, pkt.size) and 127).toByte()
        return pkt
    }

    fun buildHelloPacket(text: String, key: ByteArray, mask: String): String {
        val data = text.toByteArray(Charsets.UTF_8)
        val content = ByteArray(29)
        content[0] = 0x10
        System.arraycopy(data, 0, content, 4, minOf(data.size, 25))
        val (ru, _) = layoutsFromMask(mask)
        val k = key.firstOrNull()?.toInt()?.and(0xFF) ?: 10
        val v80 = ((k shl 8) or k) and 0xFFFF
        val encBody = teaCbcEncrypt(buildOicqPadded(content), key)
        val hdr = encodeHeader(ru, 1, 1, 0, 1, encBody.size, k, v80)
        val pkt = ByteArray(2 + hdr.size + encBody.size)
        pkt[0] = 99
        System.arraycopy(hdr, 0, pkt, 2, hdr.size)
        System.arraycopy(encBody, 0, pkt, 2 + hdr.size, encBody.size)
        pkt[1] = (crc7Buff(0, pkt, 2, pkt.size) and 127).toByte()
        return pkt.toHex()
    }

    data class DecodedUdpFrame(
        val kind: String,
        val headerLen: Int,
        val msgKey: Int,
        val cmd: Int,
        val flags: Int,
        val sendOption: Int,
        val orderId: Int?,
        val length: Int,
        val content: ByteArray,
        val crcOk: Boolean
    )

    private fun tryHeader(buf: ByteArray, layout: IntArray, k: Int, v80: Int): IntArray? {
        // Returns [sendOption, cmd, orderId(-1 if absent), flags, length, headerLen]
        var off = 2
        val n = buf.size
        var so = 0
        var cmd = 0
        var oid = -1
        var flags = 0
        var length = 0
        for (code in layout) {
            if (code !in FIELD_SIZES.indices) return null
            val sz = FIELD_SIZES[code]
            if (off + sz > n) return null
            val valDecoded = if (sz == 1) {
                (buf[off].toInt() and 0xFF) xor k
            } else {
                ((buf[off].toInt() and 0xFF) or ((buf[off + 1].toInt() and 0xFF) shl 8)) xor v80
            }
            when (code) {
                0 -> so = valDecoded
                1 -> cmd = valDecoded
                2 -> oid = valDecoded
                3 -> flags = valDecoded
                4 -> length = valDecoded
            }
            off += sz
        }
        return intArrayOf(so, cmd, oid, flags, length, off)
    }

    fun decodeUdpPacket(
        data: ByteArray,
        key: ByteArray,
        mask: String,
        neededCmds: Set<Int>? = null
    ): DecodedUdpFrame? {
        val n = data.size
        if (n < 8) return null
        val k = key.firstOrNull()?.toInt()?.and(0xFF) ?: 0
        val v80 = ((k shl 8) or k) and 0xFFFF
        val (ru, nr) = layoutsFromMask(mask)
        var crcOk: Boolean? = null
        val candidates = ArrayList<Pair<Int, DecodedUdpFrame>>(2)

        val layouts = listOf("RUDP" to ru, "nonRUDP" to nr)
        for ((kind, layout) in layouts) {
            val f = tryHeader(data, layout, k, v80) ?: continue
            val so = f[0]
            val cmd = f[1]
            val oid = if (f[2] >= 0) f[2] else null
            val flags = f[3]
            val length = f[4]
            val baseHdrLen = f[5]

            if (flags > 7 || so > 7) continue
            val ackExt = if ((flags and 4) != 0) {
                if (baseHdrLen + 3 > n) continue
                3 + ((data[baseHdrLen + 2].toInt() and 0xFF) xor k)
            } else 0
            val hdrLen = baseHdrLen + ackExt
            if (hdrLen + length != n) continue

            if (crcOk == null) {
                crcOk = ((data[1].toInt() and 127) == crc7Buff(0, data, 2, data.size))
            }

            val inNeeded = neededCmds == null || cmd in neededCmds
            var decryptedValid = false
            var ownStateValid = false

            val content: ByteArray = if ((flags and 1) != 0) {
                if (!inNeeded) {
                    ByteArray(0)
                } else {
                    val body = data.copyOfRange(hdrLen, hdrLen + length)
                    if (body.size < 8 || body.size % 8 != 0) continue
                    val dec = oicqUnpad(teaCbcDecrypt(body, key)) ?: continue
                    decryptedValid = true
                    dec
                }
            } else {
                if (!inNeeded) {
                    ByteArray(0)
                } else if (cmd == Constants.MSG_PLAYER_STATE_SYNC) {
                    if (length < 16 || data[hdrLen].toInt() != 0 || data[hdrLen + 1].toInt() != 2) {
                        ByteArray(0)
                    } else {
                        ownStateValid = true
                        data.copyOfRange(hdrLen, hdrLen + length)
                    }
                } else {
                    data.copyOfRange(hdrLen, hdrLen + length)
                }
            }

            var score = 1
            if (crcOk == true) score += 20
            if (inNeeded) score += 30
            if (decryptedValid) score += 25
            if (ownStateValid) score += 40
            if (kind == "nonRUDP" && (cmd == Constants.MSG_UDP_HELLO || cmd == Constants.MSG_UDP_ACK || cmd == Constants.MSG_UDP_PING || cmd == 2000 || cmd == Constants.MSG_PLAYER_STATE_SYNC)) {
                score += 10
            } else if (kind == "RUDP" && (cmd == Constants.MSG_RUDP_JOIN_MATCH || cmd == Constants.MSG_RUDP_PLAYER_JOIN || cmd == Constants.MSG_RUDP_MATCH_END || cmd == Constants.MSG_RUDP_DEAD)) {
                score += 10
            }

            val frame = DecodedUdpFrame(
                kind = kind,
                headerLen = hdrLen,
                msgKey = data[0].toInt() and 0xFF,
                cmd = cmd,
                flags = flags,
                sendOption = so,
                orderId = oid,
                length = length,
                content = content,
                crcOk = crcOk == true
            )
            candidates.add(score to frame)
        }
        return candidates.maxByOrNull { it.first }?.second
    }

    fun replyFor(
        frame: DecodedUdpFrame,
        key: ByteArray,
        mask: String,
        ackStyle: String = "short"
    ): Pair<String, ByteArray?> {
        val (_, nr) = layoutsFromMask(mask)
        return when (frame.cmd) {
            Constants.MSG_UDP_HELLO -> {
                if (ackStyle == "echo") {
                    val c = if (frame.content.isNotEmpty()) frame.content else byteArrayOf(0x10, 0, 0, 0)
                    "HELLO" to svFrame(91, nr, 1, 1, null, 1, c, key)
                } else {
                    "HELLO" to svFrame(104, nr, 0, 2, null, 1, byteArrayOf(1, 0), key)
                }
            }
            Constants.MSG_UDP_ACK -> {
                val c = if (frame.content.isNotEmpty()) frame.content else byteArrayOf(1, 0)
                "ACK" to svFrame(104, nr, 0, 2, null, 1, c, key)
            }
            Constants.MSG_UDP_PING -> {
                val counter = if (frame.content.size >= 4) frame.content.copyOfRange(0, 4) else frame.content
                "PING" to svFrame(109, nr, 0, 3, null, 0, counter + byteArrayOf(0, 0, 0), key, encrypted = false)
            }
            Constants.MSG_RUDP_JOIN_MATCH -> {
                "JOIN_MATCH" to svFrame(104, nr, 0, 2, null, 1, byteArrayOf(2, 0), key)
            }
            else -> "DATA" to null
        }
    }

    fun buildMatchStartupPackets(
        token: String,
        udpKeyHex: String,
        matchCode: String,
        accountId: Long,
        blockVal: Long,
        serverIp: String = "",
        region: String = "BD",
        clientVersion: String = Constants.FALLBACK_CLIENT_VERSION,
        clientVersionCode: String = "2019121229",
        accessToken: String = "",
        strongholdRaw: String = "",
        gameMode: Int = Constants.BR_MODE_ID,
        mapId: Int = Constants.BR_MAP_ID
    ): Pair<String, String> {
        val tokClean = token.trim()
        val udpKey = udpKeyHex.hexToBytes()
        val (layout, _) = layoutsFromMask(matchCode)
        val reg = region.trim().uppercase().ifEmpty { "BD" }

        if (reg == "IND") {
            val raw = (tokClean.length * 0.85).toInt()
            var p1 = raw - (raw % 40)
            while (140 + p1 > 1300 && p1 > 40) {
                p1 -= 40
            }
            p1 = p1.coerceIn(0, tokClean.length)
            val part1 = tokClean.substring(0, p1)
            val part2 = tokClean.substring(p1)
            val p1Bytes = part1.toByteArray(Charsets.UTF_8)
            val garena420 = hasSsanZig(p1Bytes.size.toLong()) + p1Bytes

            val indVer = if (clientVersion == Constants.FALLBACK_CLIENT_VERSION) "2.133.21" else clientVersion.ifBlank { "2.133.21" }
            val strongholdStr = strongholdRaw.ifBlank {
                "csoversea.stronghold.freefiremobile.com;0.0.0.0;34.126.76.45;34.87.177.14;34.87.170.230;35.185.183.57"
            }
            val cleanIp = serverIp.substringBefore(':').ifBlank { "0.0.0.0" }
            val sessionTag = System.currentTimeMillis() * 1000L
            val fingerprint = "d21389b1e7a092f0d6516dbc3733e7e74467eacf82869f1d7ca440f94d594201"

            val bodyOut = ByteArrayOutputStream()
            bodyOut.write(ulebEncode(accountId))
            bodyOut.write(ulebEncode(blockVal))
            bodyOut.write(1)
            bodyOut.write(gameMode and 0xFF)
            bodyOut.write(ulebEncode(blockVal))
            bodyOut.write(mapId and 0xFF)
            bodyOut.write(byteArrayOf(0, 0, 0, 0, 0, 0, 1, 1, 3, 1, 1))
            val regBytes = reg.toByteArray(Charsets.UTF_8)
            bodyOut.write(hasSsanZig(regBytes.size.toLong()))
            bodyOut.write(regBytes)
            bodyOut.write(byteArrayOf(0, 1, 3, 0, 1, 0, 0, 4))
            val verBytes = indVer.toByteArray(Charsets.UTF_8)
            bodyOut.write(hasSsanZig(verBytes.size.toLong()))
            bodyOut.write(verBytes)
            val vcBytes = clientVersionCode.toByteArray(Charsets.UTF_8)
            bodyOut.write(hasSsanZig(vcBytes.size.toLong()))
            bodyOut.write(vcBytes)
            val shBytes = strongholdStr.toByteArray(Charsets.UTF_8)
            bodyOut.write(hasSsanZig(shBytes.size.toLong()))
            bodyOut.write(shBytes)
            bodyOut.write(byteArrayOf(
                0, 0, 0, 0, 0, 0,
                1,
                0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                1,
                0, 0, 0, 0, 0,
                1,
                0, 0, 0, 0,
                3, 2, 0
            ))
            bodyOut.write(ulebEncode(sessionTag))
            bodyOut.write(byteArrayOf(2, 0))
            val ipBytes = cleanIp.toByteArray(Charsets.UTF_8)
            bodyOut.write(hasSsanZig(ipBytes.size.toLong()))
            bodyOut.write(ipBytes)
            val fpBytes = fingerprint.toByteArray(Charsets.UTF_8)
            bodyOut.write(hasSsanZig(fpBytes.size.toLong()))
            bodyOut.write(fpBytes)
            val p2Bytes = part2.toByteArray(Charsets.UTF_8)
            bodyOut.write(hasSsanZig(p2Bytes.size.toLong()))
            bodyOut.write(p2Bytes)

            val process = svFrame(94, layout, 2, 447, 0, 1, garena420, udpKey)
            val loading = svFrame(90, layout, 2, 448, 1, 1, bodyOut.toByteArray(), udpKey)
            return process.toHex() to loading.toHex()
        }

        val thunderJwt = if (tokClean.length > 660) tokClean.substring(0, 660) else tokClean
        val sharmaJwt = if (tokClean.length > 660) tokClean.substring(660) else ""
        val eth = thunderJwt.toByteArray(Charsets.UTF_8)
        val esh = sharmaJwt.toByteArray(Charsets.UTF_8)
        val garena420 = hasSsanZig(eth.size.toLong()) + eth

        val launchTicks = ((System.currentTimeMillis() / 1000.0 - (25.0 + random.nextDouble() * 65.0)) * 10000000.0).toLong() + 621355968000000000L
        val csoverseaBlock = Constants.CSOVERSEA_TAIL_HEX.hexToBytes() + hasSsanZig(launchTicks) + byteArrayOf(2, 0)

        val midOut = ByteArrayOutputStream()
        midOut.write("0000000001010101030101".hexToBytes())
        midOut.write(hasSsanZig(reg.length.toLong()))
        midOut.write(reg.toByteArray(Charsets.UTF_8))
        midOut.write("0001030001000004".hexToBytes())
        midOut.write(hasSsanZig(clientVersion.length.toLong()))
        midOut.write(clientVersion.toByteArray(Charsets.UTF_8))
        midOut.write(hasSsanZig(clientVersionCode.length.toLong()))
        midOut.write(clientVersionCode.toByteArray(Charsets.UTF_8))
        midOut.write(csoverseaBlock)
        val cleanIp = serverIp.substringBefore(':').ifBlank { "0.0.0.0" }
        midOut.write(hasSsanZig(cleanIp.length.toLong()))
        midOut.write(cleanIp.toByteArray(Charsets.UTF_8))
        if (accessToken.isNotBlank()) {
            val cleanAcc = accessToken.trim()
            midOut.write(hasSsanZig(cleanAcc.length.toLong()))
            midOut.write(cleanAcc.toByteArray(Charsets.UTF_8))
        }
        midOut.write(hasSsanZig(esh.size.toLong()))
        midOut.write(esh)

        val tgOut = ByteArrayOutputStream()
        tgOut.write(ulebEncode(accountId))
        tgOut.write(ulebEncode(blockVal))
        tgOut.write(ulebEncode(1L))
        tgOut.write(ulebEncode(Constants.BR_MODE_ID.toLong()))
        tgOut.write(ulebEncode(blockVal))
        tgOut.write(ulebEncode(Constants.BR_MAP_ID.toLong()))
        tgOut.write(midOut.toByteArray())

        val process = svFrame(94, layout, 2, 447, 0, 1, garena420, udpKey)
        val loading = svFrame(90, layout, 2, 448, 1, 1, tgOut.toByteArray(), udpKey)
        return process.toHex() to loading.toHex()
    }

    fun buildPlayerStateSync2001(
        keyBytes: ByteArray,
        mask: String,
        msgKey: Int,
        slot: Int,
        pos: DoubleArray,
        stick: DoubleArray,
        moveInput: DoubleArray,
        vel: DoubleArray,
        physxState: Int,
        physxPose: Int,
        facing: DoubleArray,
        netTick: Int,
        counterMs: Long,
        ackOrder: Int? = null
    ): ByteArray {
        val body = ByteArrayOutputStream(96)
        body.write(ulebEncode(((5L shl 24) or slot.toLong())))
        for (v in pos) body.write(zigzagEncode(Math.round(v)))
        for (v in stick) body.write(zigzagEncode(Math.round(v)))
        for (v in moveInput) body.write(zigzagEncode(Math.round(v)))
        for (v in vel) body.write(zigzagEncode(Math.round(v)))
        body.write(ulebEncode(physxState.toLong()))
        body.write(ulebEncode(physxPose.toLong()))
        val f0 = floatToU32(facing[0].toFloat())
        val f2 = floatToU32(facing[2].toFloat())
        body.write(byteArrayOf(
            (f0 and 0xFF).toByte(), ((f0 ushr 8) and 0xFF).toByte(),
            ((f0 ushr 16) and 0xFF).toByte(), ((f0 ushr 24) and 0xFF).toByte(),
            (f2 and 0xFF).toByte(), ((f2 ushr 8) and 0xFF).toByte(),
            ((f2 ushr 16) and 0xFF).toByte(), ((f2 ushr 24) and 0xFF).toByte()
        ))
        body.write(ulebEncode(netTick.toLong()))
        body.write(byteArrayOf(0, 0, 0))
        body.write(ulebEncode(counterMs))
        val bodyBytes = body.toByteArray()

        val k = keyBytes.firstOrNull()?.toInt()?.and(0xFF) ?: 0
        val v80 = ((k shl 8) or k) and 0xFFFF
        val flags = if (ackOrder != null) 4 else 0
        val (_, nr) = layoutsFromMask(mask)
        val hdr = encodeHeader(nr, 0, Constants.MSG_PLAYER_STATE_SYNC, null, flags, bodyBytes.size, k, v80)
        val ext = if (ackOrder != null) {
            val a = ((ackOrder and 0xFFFF) xor v80) and 0xFFFF
            byteArrayOf((a and 0xFF).toByte(), ((a ushr 8) and 0xFF).toByte(), k.toByte())
        } else ByteArray(0)

        val pkt = ByteArray(2 + hdr.size + ext.size + bodyBytes.size)
        pkt[0] = (msgKey and 0xFF).toByte()
        System.arraycopy(hdr, 0, pkt, 2, hdr.size)
        if (ext.isNotEmpty()) System.arraycopy(ext, 0, pkt, 2 + hdr.size, ext.size)
        System.arraycopy(bodyBytes, 0, pkt, 2 + hdr.size + ext.size, bodyBytes.size)
        pkt[1] = (crc7Buff(0, pkt, 2, pkt.size) and 127).toByte()
        return pkt
    }

    fun buildPhaseTick2000(
        keyBytes: ByteArray,
        mask: String,
        msgKey: Int,
        tickVal: Long,
        ackOrder: Int? = null
    ): ByteArray {
        val body = ulebEncode(tickVal)
        val k = keyBytes.firstOrNull()?.toInt()?.and(0xFF) ?: 0
        val v80 = ((k shl 8) or k) and 0xFFFF
        val flags = if (ackOrder != null) 4 else 0
        val (_, nr) = layoutsFromMask(mask)
        val hdr = encodeHeader(nr, 0, 2000, null, flags, body.size, k, v80)
        val ext = if (ackOrder != null) {
            val a = ((ackOrder and 0xFFFF) xor v80) and 0xFFFF
            byteArrayOf((a and 0xFF).toByte(), ((a ushr 8) and 0xFF).toByte(), k.toByte())
        } else ByteArray(0)
        val pkt = ByteArray(2 + hdr.size + ext.size + body.size)
        pkt[0] = (msgKey and 0xFF).toByte()
        System.arraycopy(hdr, 0, pkt, 2, hdr.size)
        if (ext.isNotEmpty()) System.arraycopy(ext, 0, pkt, 2 + hdr.size, ext.size)
        System.arraycopy(body, 0, pkt, 2 + hdr.size + ext.size, body.size)
        pkt[1] = (crc7Buff(0, pkt, 2, pkt.size) and 127).toByte()
        return pkt
    }

    // --- IND-Exact UDP Helpers (RcGloryInd.py parity, isolated from BD/non-IND) ---

    fun isIndReliable(cmd: Int, so: Int): Boolean {
        if (cmd == 2 || so !in 1..5) return false
        return ((0x13 shr (so - 1)) and 1) != 0
    }

    fun genIndMsgKey(cmd: Int, so: Int): Int {
        return if (isIndReliable(cmd, so)) random.nextInt(90, 100) else random.nextInt(100, 110)
    }

    fun parseIndOrderMask(mask: String): IntArray {
        val clean = mask.trim()
        if (clean.length != 5) return intArrayOf(0, 1, 2, 3, 4)
        val arr = IntArray(5) { idx -> clean[idx].digitToIntOrNull() ?: -1 }
        return if (arr.sorted() == listOf(0, 1, 2, 3, 4)) arr else intArrayOf(0, 1, 2, 3, 4)
    }

    fun encodeIndUdp(
        cmd: Int,
        so: Int,
        oid: Int,
        flags: Int,
        body: ByteArray,
        key: ByteArray,
        order: IntArray
    ): ByteArray {
        val reliable = isIndReliable(cmd, so)
        val payload = if ((flags and 1) != 0) teaCbcEncrypt(buildOicqPadded(body), key) else body
        val k = key.firstOrNull()?.toInt()?.and(0xFF) ?: 0
        val kk = (k or (k shl 8)) and 0xFFFF
        val out = ByteArrayOutputStream(16 + payload.size)
        out.write(genIndMsgKey(cmd, so) and 0xFF)
        out.write(0)
        for (fid in order) {
            if (fid == 2 && !reliable) continue
            when (fid) {
                0 -> out.write((so xor k) and 0xFF)
                1 -> {
                    val v = (cmd xor kk) and 0xFFFF
                    out.write(v and 0xFF)
                    out.write((v ushr 8) and 0xFF)
                }
                2 -> {
                    val v = (oid xor kk) and 0xFFFF
                    out.write(v and 0xFF)
                    out.write((v ushr 8) and 0xFF)
                }
                3 -> out.write((flags xor k) and 0xFF)
                4 -> {
                    val v = (payload.size xor kk) and 0xFFFF
                    out.write(v and 0xFF)
                    out.write((v ushr 8) and 0xFF)
                }
            }
        }
        out.write(payload)
        val pkt = out.toByteArray()
        pkt[1] = (crc7Buff(0, pkt, 2, pkt.size) and 127).toByte()
        return pkt
    }

    data class IndDecodedUdpFrame(
        val msgKey: Int,
        val cmd: Int,
        val orderId: Int,
        val flags: Int,
        val sendOption: Int,
        val reliable: Boolean,
        val body: ByteArray
    )

    fun decodeIndUdp(pkt: ByteArray, key: ByteArray, order: IntArray): IndDecodedUdpFrame? {
        if (pkt.size < 8) return null
        val k = key.firstOrNull()?.toInt()?.and(0xFF) ?: 0
        val kk = (k or (k shl 8)) and 0xFFFF
        val mk = pkt[0].toInt() and 0xFF
        val crc = pkt[1].toInt() and 0xFF
        if (mk !in 90..110) return null
        if (crc7Buff(0, pkt, 2, pkt.size) != crc) return null
        val reliable = mk < 100
        val hdr = if (reliable) 10 else 8
        if (pkt.size < hdr) return null
        var off = 2
        var so = 0
        var cmd = 0
        var oid = 0
        var flags = 0
        for (fid in order) {
            if (fid == 2 && !reliable) continue
            if (fid == 0 || fid == 3) {
                if (off + 1 > pkt.size) return null
                val v = (pkt[off].toInt() and 0xFF) xor k
                off += 1
                if (fid == 0) so = v else flags = v
            } else {
                if (off + 2 > pkt.size) return null
                val raw16 = (pkt[off].toInt() and 0xFF) or ((pkt[off + 1].toInt() and 0xFF) shl 8)
                val v = raw16 xor kk
                off += 2
                when (fid) {
                    1 -> cmd = v
                    2 -> oid = v
                }
            }
        }
        val payload = pkt.copyOfRange(off.coerceAtMost(pkt.size), pkt.size)
        val body = if ((flags and 1) != 0) {
            if (payload.size < 8 || payload.size % 8 != 0) return null
            oicqUnpad(teaCbcDecrypt(payload, key)) ?: return null
        } else {
            payload
        }
        return IndDecodedUdpFrame(
            msgKey = mk,
            cmd = cmd,
            orderId = oid,
            flags = flags,
            sendOption = so,
            reliable = reliable,
            body = body
        )
    }

    fun buildIndHelloPacket(accountId: Long, prefix: String, key: ByteArray, order: IntArray): ByteArray {
        val raw = "${accountId}_$prefix".toByteArray(Charsets.UTF_8)
        val body = ByteArray(4 + raw.size + 9)
        body[0] = (raw.size and 0xFF).toByte()
        body[1] = ((raw.size ushr 8) and 0xFF).toByte()
        body[2] = ((raw.size ushr 16) and 0xFF).toByte()
        body[3] = ((raw.size ushr 24) and 0xFF).toByte()
        System.arraycopy(raw, 0, body, 4, raw.size)
        return encodeIndUdp(1, 1, 0, 1, body, key, order)
    }

    fun splitIndJwtToken(jwt: String): Pair<String, String> {
        val clean = jwt.trim()
        val raw = (clean.length * 0.85).toInt()
        var p1 = raw - (raw % 40)
        while (40 + 100 + p1 > 1300 && p1 > 40) {
            p1 -= 40
        }
        p1 = p1.coerceIn(0, clean.length)
        return clean.substring(0, p1) to clean.substring(p1)
    }

    fun buildIndJoinPrepareBody(tok1: String): ByteArray {
        val b = tok1.toByteArray(Charsets.UTF_8)
        return hasSsanZig(b.size.toLong()) + b
    }

    fun decodeIndServerTime(body: ByteArray?): Pair<Long, Int>? {
        if (body == null || body.isEmpty()) return null
        val pair = readVarint(body, 0) ?: return null
        val tick = pair.first
        val p = pair.second
        val phase = if (p < body.size) (body[p].toInt() and 0xFF) else 0
        return tick to phase
    }

    fun buildIndSyncTimeAck(serverTick: Long): ByteArray =
        ulebEncode(serverTick and 0xFFFFFFFFL)

    fun buildIndPingBody(tickMs: Long = (System.currentTimeMillis() and 0xFFFFFFFFL)): ByteArray {
        val out = ByteArrayOutputStream(16)
        out.write(zigzagEncode(tickMs))
        out.write(zigzagEncode(0L))
        out.write(zigzagEncode(0L))
        out.write(zigzagEncode(0L))
        return out.toByteArray()
    }

    fun buildInd448Body(
        accountId: Long,
        matchId: Long,
        gameMode: Int,
        mapId: Int,
        country: String,
        clientVersion: String,
        clientVersionCode: String,
        clientUrl: String,
        sessionTag: Long,
        clientIp: String,
        clientFingerprint: String,
        tokenPart2: String,
        matchMode: Int = 2
    ): ByteArray {
        fun wrStr(o: ByteArrayOutputStream, s: String) {
            val b = s.toByteArray(Charsets.UTF_8)
            o.write(hasSsanZig(b.size.toLong()))
            o.write(b)
        }
        val o = ByteArrayOutputStream(256)
        o.write(ulebEncode(accountId))
        o.write(ulebEncode(matchId))
        o.write(1)
        o.write(gameMode and 0xFF)
        o.write(ulebEncode(matchId))
        o.write(mapId and 0xFF)
        o.write(byteArrayOf(0, 0, 0, 0, 0, 0, 1, 1, 3, 1, 1))
        wrStr(o, country)
        o.write(byteArrayOf(0, 1, 3, 0, 1, 0, 0, 4))
        wrStr(o, clientVersion)
        wrStr(o, clientVersionCode)
        wrStr(o, clientUrl)
        o.write(byteArrayOf(0, 0, 0, 0, 0))
        wrStr(o, "")
        o.write(1)
        wrStr(o, "")
        wrStr(o, "")
        o.write(byteArrayOf(0, 0, 0, 0, 0, 0, 0))
        wrStr(o, "")
        o.write(byteArrayOf(0, 0, 1, 0, 0, 0, 0, 0, 1))
        wrStr(o, "")
        o.write(byteArrayOf(0, 0, 0, 3, (matchMode and 0xFF).toByte(), 0))
        o.write(ulebEncode(sessionTag))
        o.write(byteArrayOf(2, 0))
        wrStr(o, clientIp)
        wrStr(o, clientFingerprint)
        wrStr(o, tokenPart2)
        return o.toByteArray()
    }
}
