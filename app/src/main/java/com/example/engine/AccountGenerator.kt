package com.example.engine

import com.example.core.Constants
import com.example.core.CryptoProto
import com.example.core.NetworkOptimizer
import com.example.data.AccountCredentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

data class VersionConfig(
    val releaseVersion: String,
    val remoteVersion: String,
    val loginUrl: String,
    val gopUrl: String,
    val appVersion: String,
    val gopUrls: List<String> = listOf(gopUrl)
)

class AccountGenerator(private val networkOptimizer: NetworkOptimizer) {

    companion object {
        private const val GEN_THREADS = 2
        private const val REGISTER_INTERVAL_MS = 3000L
        private const val DEFAULT_GAME_VERSION = "1.132.1"
        private const val DEFAULT_RELEASE_VERSION = "OB55"
        private const val DEFAULT_LOGIN_URL = "https://loginbp.ppmainecoonghj.com/"
        private const val DEFAULT_GOP_URL = "https://ffmconnect.ppmainecoonghj.com"

        private val VALID_SERVERS = setOf(
            "BD", "IND", "ME", "ID", "VN", "TH", "PK", "TW",
            "RU", "SAC", "BR", "NA", "SG", "US", "EUROPE"
        )

        private val REGION_LANG = mapOf(
            "ME" to "rc_me",
            "IND" to "rc_ind",
            "ID" to "rc_id",
            "VN" to "rc_vn",
            "TH" to "rc_th",
            "BD" to "rc_bd",
            "PK" to "rc_pk",
            "TW" to "rc_tw",
            "RU" to "rc_ru",
            "SAC" to "rc_sac",
            "BR" to "rc_br",
            "NA" to "rc_na",
            "SG" to "rc_sg",
            "US" to "rc_us",
            "EUROPE" to "rc_eu"
        )

        private val REGION_META = mapOf(
            "BD" to Triple("103.230.105.1", "Dhaka", "C"),
            "PK" to Triple("39.53.142.10", "Lahore", "PB"),
            "IND" to Triple("152.59.31.224", "Jabalpur", "MP"),
            "ID" to Triple("114.124.210.5", "Jakarta", "JK"),
            "VN" to Triple("113.190.240.8", "Hanoi", "HN"),
            "TH" to Triple("171.96.170.12", "Bangkok", "10"),
            "ME" to Triple("94.200.145.3", "Dubai", "DU"),
            "SG" to Triple("116.14.88.20", "Singapore", "01"),
            "BR" to Triple("177.38.120.4", "Sao Paulo", "SP"),
            "SAC" to Triple("190.45.110.9", "Santiago", "RM"),
            "NA" to Triple("104.28.14.22", "Dallas", "TX"),
            "US" to Triple("172.58.90.11", "New York", "NY"),
            "EUROPE" to Triple("85.214.132.7", "Berlin", "BE"),
            "RU" to Triple("95.165.140.2", "Moscow", "MOW"),
            "TW" to Triple("114.32.110.6", "Taipei", "TPE")
        )

        private val DEVICE_MODELS = listOf(
            Triple("SM-E135F", "samsung SM-E135F", "Android 14"),
            Triple("SM-A125F", "samsung SM-A125F", "Android 12"),
            Triple("SM-A225F", "samsung SM-A225F", "Android 13"),
            Triple("SM-G991B", "samsung SM-G991B", "Android 13"),
            Triple("SM-M325F", "samsung SM-M325F", "Android 13"),
            Triple("Redmi Note 10", "Xiaomi Redmi Note 10", "Android 12"),
            Triple("Redmi Note 11", "Xiaomi Redmi Note 11", "Android 13"),
            Triple("M2101K7AG", "Xiaomi M2101K7AG", "Android 12"),
            Triple("CPH2219", "OPPO CPH2219", "Android 12"),
            Triple("CPH2365", "OPPO CPH2365", "Android 13"),
            Triple("vivo 1904", "vivo 1904", "Android 11"),
            Triple("V2111", "vivo V2111", "Android 12"),
            Triple("RMX3263", "realme RMX3263", "Android 12"),
            Triple("RMX3511", "realme RMX3511", "Android 13"),
            Triple("moto g(30)", "motorola moto g(30)", "Android 12")
        )

        private val DEVICE_CPUS = listOf(
            "ARMv7 VFPv3 NEON VMH",
            "ARMv8-A NEON",
            "ARMv7 VFPv3 NEON",
            "ARMv8.2-A NEON"
        )

        private val DEVICE_GPUS = listOf(
            "Adreno (TM) 640", "Adreno (TM) 610", "Adreno (TM) 619",
            "Mali-G52", "Mali-G57", "Mali-G68", "Mali-G77",
            "PowerVR Rogue GE8320"
        )

        private val DEVICE_MEMS = listOf("1993", "2048", "3072", "4096", "6144")

        private val SDK_VERSIONS = listOf("4.0.44", "4.0.42", "4.0.40", "4.0.38", "4.0.36", "4.0.34")
        private val BUILD_NUMS = listOf(
            "2019118525", "2019118524", "2019118523", "2019118522",
            "2019118521", "2019118520", "2019118519", "2019118518"
        )

        // Exact 9-byte literal from RcAccountCore.py field 102: b'\x11]\x12FW\t\r\x05c'
        private val FIELD_102_BYTES = byteArrayOf(0x11, 0x5D, 0x12, 0x46, 0x57, 0x09, 0x0D, 0x05, 0x63)

        private val GGRE_BYTES: ByteArray by lazy {
            with(CryptoProto) { Constants.GGRE_HEX.hexToBytes() }
        }

        private fun currentFormattedTime(): String =
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

        fun buildPayloads(
            accessToken: String,
            openId: String,
            platform: String,
            version: String,
            langCode: String = "en",
            region: String = "BD",
            timeStr: String? = null
        ): Pair<ByteArray, ByteArray> {
            val regUp = region.trim().uppercase().ifEmpty { "BD" }
            val deviceGuid = "Google|${UUID.randomUUID()}"
            val (ipAddr, cityName, stateCode) = REGION_META[regUp] ?: Triple("103.230.105.1", "Dhaka", "C")
            val platformInt = platform.toIntOrNull() ?: 4
            val nowStr = timeStr?.takeIf { it.isNotBlank() } ?: currentFormattedTime()

            val base = linkedMapOf<Int, Any?>(
                3 to nowStr,
                4 to "free fire",
                5 to 1,
                7 to version,
                8 to "Android OS 14 / API-34 (UP1A.231005.007/E135FXXSEEZE2)",
                9 to "Handheld",
                10 to "Carrier",
                11 to "CarrierDataNetwork",
                12 to 1672,
                13 to 750,
                14 to "338",
                15 to "ARMv7 VFPv3 NEON | 2002 | 8",
                16 to 3702,
                17 to "Mali-G52",
                18 to "OpenGL ES 3.2 v1.r38p1-01bet0-mbs2v41_0.6d20ec041e51b2f2d25dfc265586ebe8",
                19 to deviceGuid,
                20 to ipAddr,
                21 to langCode,
                22 to openId,
                23 to platform,
                24 to "Handheld",
                25 to "samsung SM-E135F",
                26 to regUp,
                29 to accessToken,
                30 to 1,
                41 to "Carrier",
                42 to "4G",
                57 to "7428b253defc164018c604a1ebbfebdf",
                60 to 52037,
                61 to 12263,
                62 to 3723,
                63 to 3,
                64 to 12391,
                65 to 52037,
                66 to 12391,
                67 to 52037,
                73 to 2,
                74 to "/data/app/~~11cX1I9a2OsbN_4l-XiBnQ==/com.dts.freefireth-kdI9kYLF2ST2SRTJZatjvg==/lib/arm",
                76 to 1,
                77 to "b8e0cd5e295eee42f5860d3c86e483dd|/data/app/~~11cX1I9a2OsbN_4l-XiBnQ==/com.dts.freefireth-kdI9kYLF2ST2SRTJZatjvg==/base.apk",
                78 to 3,
                79 to 1,
                81 to "32",
                83 to "2019121229",
                85 to 3,
                86 to "OpenGLES2",
                87 to 8191,
                88 to platformInt,
                92 to 15209,
                93 to "android",
                94 to "KqsHTwH/RGDN0MR+yzK71UI7UefpWrsmG5ee3Tj9n/77BoOFLy3WyYYAq6Av9aKZZZ6co5fPLnK3H5kNh6NZWIF1ZR6ECQoFo/zw4raRlEZLQTxu",
                95 to 111207,
                96 to """{"cur_rate":null,"support_etc2":false}""",
                97 to 1,
                100 to platform,
                102 to FIELD_102_BYTES,
                104 to 5218,
                105 to 1,
                106 to "https://dl-bs.ggpolarbear.com/live/ABHotUpdates/|https://core-bs.ggpolarbear.com/live/ABHotUpdates/|ac2c27398b1d5d95a4b6b6e04fa94066",
                107 to "1.7808b26c4b1c200c"
            )

            val major = LinkedHashMap<Int, Any?>(base).apply {
                put(99, platform)
            }
            val loginData: Map<Int, Any?> = if (regUp == "IND") {
                linkedMapOf<Int, Any?>(
                    3 to nowStr,
                    4 to "free fire",
                    5 to 1,
                    7 to version,
                    8 to "Android OS 15 / API-35 (V1TDS35H.83-20-5-14/24971a-330658)",
                    9 to "Handheld",
                    10 to "airtel",
                    11 to "WIFI",
                    12 to 2400,
                    13 to 1080,
                    14 to "400",
                    15 to "ARM64 FP ASIMD AES | 2200 | 8",
                    16 to 7612,
                    17 to "PowerVR B-Series BXM-8-256",
                    18 to "OpenGL ES 3.2 build 1.15@6133110",
                    19 to deviceGuid,
                    20 to "152.59.31.224",
                    21 to langCode,
                    22 to openId,
                    23 to platform,
                    24 to "Handheld",
                    25 to "motorola moto g54 5G",
                    26 to "IND",
                    29 to accessToken,
                    30 to 1,
                    41 to "airtel",
                    42 to "WIFI",
                    57 to "7428b253defc164018c604a1ebbfebdf",
                    60 to 114357,
                    61 to 19849,
                    62 to 639,
                    64 to 20374,
                    65 to 114357,
                    66 to 20374,
                    67 to 114357,
                    73 to 3,
                    74 to "/data/app/~~Mr6cMT79PYUj97KuJGEBrQ==/com.garena.game.ffi-aofv3G1fCx5GFdDg47Oi8Q==/lib/arm64",
                    76 to 3,
                    77 to "dd9d4c174e0472d34b7fd34bd5924bc9|/data/app/~~Mr6cMT79PYUj97KuJGEBrQ==/com.garena.game.ffi-aofv3G1fCx5GFdDg47Oi8Q==/base.apk",
                    78 to 3,
                    79 to 2,
                    81 to "64",
                    83 to "2019121269",
                    85 to 3,
                    86 to "OpenGLES2",
                    87 to 3071,
                    88 to platformInt,
                    90 to "Jabalpur",
                    91 to "MP",
                    92 to 11422,
                    93 to "android",
                    94 to "KqsHTwQQgziZ3ASdbaca24VYSnL1s1FSwpGOcobnswClOF330XNEm0smFYu9mxXsmAn5qsy+61LhDMGQPqiWErJVyRTho7rxHMyzIRWWecvKC9ik",
                    95 to 111207,
                    96 to """{"cur_rate":[60,30,90,120],"support_etc2":false}""",
                    99 to "0",
                    100 to platform,
                    102 to ByteArray(0),
                    104 to 22481,
                    105 to 1,
                    106 to "https://dl-tata.freefireind.in/live/ABHotUpdates/|https://core-tata.freefireind.in/live/ABHotUpdates/|ac2c27398b1d5d95a4b6b6e04fa94066",
                    107 to "1.1686d744a88f55b9"
                )
            } else {
                LinkedHashMap<Int, Any?>(base).apply {
                    put(90, cityName)
                    put(91, stateCode)
                    put(99, "0")
                    put(103, 1)
                }
            }

            val proto1 = CryptoProto.createProto(major)
            val proto2 = CryptoProto.createProto(loginData)
            return CryptoProto.aesEncrypt(proto1) to CryptoProto.aesEncrypt(proto2)
        }

        fun buildIndRuntimeLoginPayload(
            accessToken: String,
            openId: String,
            deviceId: String,
            timeStr: String? = null
        ): ByteArray {
            val nowStr = timeStr?.takeIf { it.isNotBlank() } ?: currentFormattedTime()
            val indPayload = linkedMapOf<Int, Any?>(
                3 to nowStr,
                4 to "free fire",
                5 to 4,
                7 to "2.133.21",
                8 to "Android OS 14 / API-34 (UP1A.231005.007/BDFTUZUH)",
                9 to "Handheld",
                10 to "airtel",
                11 to "CarrierDataNetwork",
                12 to 1440,
                13 to 3200,
                14 to "425",
                15 to "ARM64 FP ASIMD AES VMH | 2066 | 10",
                16 to 3949,
                17 to "Mali-G710",
                18 to "OpenGL ES 3.2 v1.r38p1-01eac0",
                19 to deviceId.ifBlank { "Google|b8bfce91-b96b-4657-9185-cc4017cf6037" },
                20 to "27.59.99.160",
                21 to "hi",
                22 to openId,
                23 to "4",
                24 to "Handheld",
                25 to "samsung SM-G998B",
                26 to "IND",
                29 to accessToken,
                30 to 1,
                41 to "airtel",
                42 to "CarrierDataNetwork",
                57 to "1ac4b80ecf0478a44203bf8fac6120f5",
                60 to 226646,
                61 to 121360,
                62 to 4402,
                63 to 980,
                64 to 121360,
                65 to 226646,
                66 to 121360,
                67 to 226646,
                73 to 2,
                74 to "/data/app/~~BdftuZUhKyiCERUV7PY6TA==/com.dts.freefiremax-com22605==/lib/arm64",
                76 to 2,
                77 to "36566d5825a0a999426222a3c5ab5e55|/data/app/~~BdftuZUhKyiCERUV7PY6TA==/com.dts.freefiremax-com70302==/base.apk",
                78 to 2,
                79 to 2,
                81 to "64",
                83 to "2019118527",
                85 to 3,
                86 to "OpenGLES3",
                87 to 8191,
                88 to 4,
                92 to 11753,
                93 to "android_max",
                94 to "6HzIMHpBzSzRdw5SjTXYZjC2ixN1EwRbjvt9Q9KblUozp49+AUHaAr7P",
                95 to 111207,
                96 to """{"cur_rate":[90,60],"support_etc2":false}""",
                97 to 1,
                99 to "4",
                100 to "4",
                104 to 6753,
                105 to 1,
                106 to "https://dl-tata.freefireind.in/live/ABHotUpdates/|https://core-tata.freefireind.in/live/ABHotUpdates/|ac2c27398b1d5d95a4b6b6e04fa94066",
                107 to "1.1686d744a88f55b9"
            )
            return CryptoProto.aesEncrypt(CryptoProto.createProto(indPayload))
        }
    }

    private val vcCache = ConcurrentHashMap<String, Triple<Long, Boolean, VersionConfig>>()
    private val registerRateMutex = Mutex()
    @Volatile private var lastRegisterTsMs: Long = 0L
    @Volatile private var rateLimitPauseUntilMs: Long = 0L

    private val mediaTypeJson = "application/json; charset=utf-8".toMediaType()
    private val mediaTypeForm = "application/x-www-form-urlencoded".toMediaType()
    @Volatile private var clockDeltaSec: Long? = null
    @Volatile private var clockSyncedAtMs: Long = 0L

    private fun buildDiverseClients(
        timeoutSec: Long,
        followRedirects: Boolean = true
    ): List<okhttp3.OkHttpClient> = listOf(
        networkOptimizer.httpClient.newBuilder()
            .followRedirects(followRedirects)
            .followSslRedirects(followRedirects)
            .callTimeout(timeoutSec, TimeUnit.SECONDS)
            .readTimeout(timeoutSec, TimeUnit.SECONDS)
            .build(),
        networkOptimizer.http1Client.newBuilder()
            .followRedirects(followRedirects)
            .followSslRedirects(followRedirects)
            .callTimeout(timeoutSec, TimeUnit.SECONDS)
            .readTimeout(timeoutSec, TimeUnit.SECONDS)
            .build(),
        networkOptimizer.http1SystemClient.newBuilder()
            .followRedirects(followRedirects)
            .followSslRedirects(followRedirects)
            .callTimeout(timeoutSec, TimeUnit.SECONDS)
            .readTimeout(timeoutSec, TimeUnit.SECONDS)
            .build(),
        networkOptimizer.fastHttpClient.newBuilder()
            .followRedirects(followRedirects)
            .followSslRedirects(followRedirects)
            .callTimeout(timeoutSec, TimeUnit.SECONDS)
            .readTimeout(timeoutSec, TimeUnit.SECONDS)
            .build()
    )

    data class GeneratedDeviceInfo(
        val model: String,
        val deviceName: String,
        val android: String,
        val api: Int,
        val build: String,
        val cpu: String,
        val gpu: String,
        val mem: String,
        val mac: String,
        val deviceId: String
    )

    data class RegisterResult(
        val uid: String,
        val device: GeneratedDeviceInfo,
        val datadome: String
    )

    data class GrantTokenResult(
        val openId: String,
        val accessToken: String,
        val platform: String
    )

    data class MajorLoginParsed(
        val accountId: Long?,
        val region: String?,
        val jwt: String,
        val url: String?,
        val key: ByteArray,
        val iv: ByteArray,
        val serverTime: Long?,
        val strongholdRaw: String = ""
    )

    data class LoginDataParsed(
        val level: Int,
        val exp: Long,
        val likes: Int,
        val nickname: String?,
        val accountId: Long?,
        val functionalAddrs: String,
        val informationalAddrs: String
    )

    private fun generateDeviceInfo(seed: String? = null): GeneratedDeviceInfo {
        val (model, deviceName, android) = if (seed == null) {
            DEVICE_MODELS.random()
        } else {
            val idx = (seed.hashCode() and 0x7FFFFFFF) % DEVICE_MODELS.size
            DEVICE_MODELS[idx]
        }
        val devUuid = if (seed == null) {
            UUID.randomUUID()
        } else {
            UUID.nameUUIDFromBytes("rcglory:$seed".toByteArray(Charsets.UTF_8))
        }
        val alphanum = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        return GeneratedDeviceInfo(
            model = model,
            deviceName = deviceName,
            android = android,
            api = Random.nextInt(30, 35),
            build = buildString { repeat(6) { append(alphanum[Random.nextInt(alphanum.length)]) } },
            cpu = DEVICE_CPUS.random(),
            gpu = DEVICE_GPUS.random(),
            mem = DEVICE_MEMS.random(),
            mac = (0 until 6).joinToString(":") { "%02x".format(Random.nextInt(0, 256)) },
            deviceId = "02-$devUuid"
        )
    }

    private fun generatePassword(customPassword: String? = null): String {
        if (!customPassword.isNullOrBlank()) return customPassword
        return "RiduanCodex_RcGlory_${Random.nextInt(100000, 1000000)}"
    }

    private fun generateName(prefix: String = Constants.CALIB_P1): String {
        val cleanPrefix = prefix.trim().let {
            if (it.isEmpty() || it == "RcGlory") Constants.CALIB_P1 else it
        }
        val suffix = buildString { repeat(5) { append(Random.nextInt(0, 10)) } }
        return "$cleanPrefix$suffix"
    }

    private fun generateDatadome(): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789~_-.!*'()"
        val length = Random.nextInt(150, 201)
        return buildString(length) {
            repeat(length) { append(chars[Random.nextInt(chars.length)]) }
        }
    }

    private fun generateSignature(payload: String): String =
        CryptoProto.hmacSha256Hex(Constants.API_KEY, payload.toByteArray(Charsets.UTF_8))

    private fun normalizeServerUrl(url: String?, region: String = "BD"): String =
        Constants.normalizeServerUrl(url, region)

    private fun currentFormattedTime(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        return fmt.format(Date())
    }

    suspend fun versionConfig(region: String): VersionConfig = withContext(Dispatchers.IO) {
        val regUp = region.trim().uppercase().ifEmpty { "BD" }
        val now = System.currentTimeMillis()
        vcCache[regUp]?.let { (ts, isLive, cfg) ->
            val maxAge = if (isLive) 300_000L else 10_000L
            if (now - ts < maxAge) return@withContext cfg
        }

        val url =
            "${Constants.VERSION_CHECK_URL}?version=$DEFAULT_GAME_VERSION&lang=en&device=android" +
                "&channel=android&appsttore=googleplay&region=$regUp&whitelist_version=1.3.0" +
                "&whitelist_sp_version=1.0.0&device_name=google%20G011A" +
                "&device_CPU=ARMv7%20VFPv3%20NEON%20VMH&device_GPU=Adreno%20(TM)%20640&device_mem=1993"

        val clients = buildDiverseClients(timeoutSec = 10L)
        for (client in clients) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", Constants.UNITY_USER_AGENT)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("Accept", "*/*")
                    .header("X-GA-SV", (System.currentTimeMillis() / 1000L).toString())
                    .header("X-Unity-Version", Constants.UNITY_VERSION)
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string()
                        if (!body.isNullOrBlank()) {
                            val json = JSONObject(body)
                            val relVer = json.optString("latest_release_version").ifBlank { DEFAULT_RELEASE_VERSION }
                            var loginUrl = json.optString("server_url").trim()
                            val gameVer = json.optString("remote_version").ifBlank { DEFAULT_GAME_VERSION }
                            val gopUrlRaw = json.optString("gop_url")
                            val gops = (gopUrlRaw.split(";").map { it.trim().trimEnd('/') } + DEFAULT_GOP_URL.trimEnd('/'))
                                .filter { it.isNotEmpty() }
                                .distinct()
                            val gop1 = gops.firstOrNull() ?: DEFAULT_GOP_URL
                            if (loginUrl.isNotEmpty() && !loginUrl.endsWith("/")) {
                                loginUrl += "/"
                            }
                            if (loginUrl.isNotEmpty() && gop1.isNotEmpty()) {
                                val cfg = VersionConfig(relVer, gameVer, loginUrl, gop1, gameVer, gops)
                                vcCache[regUp] = Triple(now, true, cfg)
                                return@withContext cfg
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        val fallback = VersionConfig(
            releaseVersion = DEFAULT_RELEASE_VERSION,
            remoteVersion = DEFAULT_GAME_VERSION,
            loginUrl = DEFAULT_LOGIN_URL,
            gopUrl = DEFAULT_GOP_URL,
            appVersion = DEFAULT_GAME_VERSION,
            gopUrls = listOf(DEFAULT_GOP_URL, "https://100067.connect.garena.com")
        )
        vcCache[regUp] = Triple(now, false, fallback)
        fallback
    }

    suspend fun getReferenceTime(): Pair<Long, String> = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        val cachedDelta = clockDeltaSec
        if (cachedDelta != null && nowMs - clockSyncedAtMs < 900_000L) {
            val ts = (nowMs / 1000L) + cachedDelta
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("GMT")
            }
            return@withContext ts to fmt.format(Date(ts * 1000L))
        }
        val probeClient = networkOptimizer.http1SystemClient.newBuilder()
            .connectTimeout(1500, TimeUnit.MILLISECONDS)
            .readTimeout(1500, TimeUnit.MILLISECONDS)
            .callTimeout(1800, TimeUnit.MILLISECONDS)
            .build()
        for (probeUrl in listOf("https://1.1.1.1", "https://www.google.com")) {
            try {
                val req = Request.Builder().url(probeUrl).head().build()
                probeClient.newCall(req).execute().use { resp ->
                    val dateHdr = resp.header("Date")
                    if (!dateHdr.isNullOrBlank()) {
                        val parser = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US).apply {
                            timeZone = TimeZone.getTimeZone("GMT")
                        }
                        val parsed = parser.parse(dateHdr)
                        if (parsed != null) {
                            val srvSec = parsed.time / 1000L
                            clockDeltaSec = srvSec - (System.currentTimeMillis() / 1000L)
                            clockSyncedAtMs = System.currentTimeMillis()
                            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
                                timeZone = TimeZone.getTimeZone("GMT")
                            }
                            return@withContext srvSec to fmt.format(parsed)
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        val ts = System.currentTimeMillis() / 1000L
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("GMT")
        }
        ts to fmt.format(Date(ts * 1000L))
    }

    private suspend fun rateLimitRegister() {
        registerRateMutex.withLock {
            val now = System.currentTimeMillis()
            val waitInterval = REGISTER_INTERVAL_MS - (now - lastRegisterTsMs)
            val waitCooldown = rateLimitPauseUntilMs - now
            val wait = maxOf(waitInterval, waitCooldown)
            if (wait > 0L) {
                delay(wait)
            }
            lastRegisterTsMs = System.currentTimeMillis()
        }
    }

    suspend fun registerAccount(
        password: String,
        gopUrl: String,
        appVersion: String,
        targetRegion: String = "BD",
        gopUrls: List<String> = emptyList()
    ): RegisterResult? = registerAccountDetailed(password, gopUrl, appVersion, targetRegion, gopUrls).first

    private suspend fun registerAccountDetailed(
        password: String,
        gopUrl: String,
        appVersion: String,
        targetRegion: String = "BD",
        gopUrls: List<String> = emptyList()
    ): Pair<RegisterResult?, String> = withContext(Dispatchers.IO) {
        val device = generateDeviceInfo()
        val datadome = generateDatadome()

        val payload = JSONObject().apply {
            put("app_id", 100067)
            put("client_type", 2)
            put("password", password)
            put("source", 2)
        }.toString()

        val sdkVersion = SDK_VERSIONS.random()
        val buildNum = BUILD_NUMS.random()
        val regUp = targetRegion.trim().uppercase().ifEmpty { "BD" }
        val countryCode = when (regUp) {
            "EUROPE" -> "GB"
            "NA", "SAC" -> "US"
            else -> regUp
        }
        val ua = "GarenaMSDK/$sdkVersion(${device.model} ;${device.android};en;$countryCode;app $appVersion $buildNum;)"

        val urls = (listOf(gopUrl.trimEnd('/')) + gopUrls.map { it.trimEnd('/') } + listOf(
            DEFAULT_GOP_URL,
            "https://100067.connect.garena.com"
        )).filter { it.isNotBlank() }.distinct()

        val timeoutSec = Random.nextInt(14, 21).toLong()
        val clients = buildDiverseClients(timeoutSec = timeoutSec, followRedirects = false)
        var lastError = "no_response"

        for (base in urls) {
            val reqBuilder = Request.Builder()
                .url("$base/api/v2/oauth/guest:register")
                .header("User-Agent", ua)
                .header("Cookie", "datadome=$datadome")
                .header("Authorization", "Signature ${generateSignature(payload)}")
                .header("Accept", if (Random.nextBoolean()) "application/json" else "application/json, text/plain, */*")
                .header("Content-Type", "application/json; charset=utf-8")
                .header("X-Device-Model", device.deviceName)
                .header("X-OS-Version", device.android)
                .header("X-Device-Id", device.deviceId)
                .header("Cache-Control", listOf("no-cache", "no-store", "max-age=0").random())

            if (Random.nextFloat() < 0.5f) {
                reqBuilder.header("X-Request-Id", UUID.randomUUID().toString())
            }
            if (Random.nextFloat() < 0.4f) {
                reqBuilder.header("X-Session-Id", UUID.randomUUID().toString().replace("-", ""))
            }
            if (Random.nextFloat() < 0.3f) {
                reqBuilder.header("X-Client-Version", "${Random.nextInt(1, 10)}.${Random.nextInt(0, 21)}.${Random.nextInt(0, 100)}")
            }
            val request = reqBuilder.post(payload.toRequestBody(mediaTypeJson)).build()

            for (client in clients) {
                try {
                    client.newCall(request).execute().use { resp ->
                        if (resp.code == 429) {
                            rateLimitPauseUntilMs = System.currentTimeMillis() + 6_500L
                            lastError = "HTTP 429"
                            return@use
                        }
                        val text = resp.body?.string()
                        if (text.isNullOrBlank()) {
                            lastError = "HTTP ${resp.code}"
                            return@use
                        }
                        val json = JSONObject(text)
                        val code = json.optInt("code", -1)
                        if (code == 0) {
                            val uid = json.optJSONObject("data")?.opt("uid")?.toString().orEmpty()
                            if (uid.isNotEmpty()) {
                                return@withContext RegisterResult(uid = uid, device = device, datadome = datadome) to "ok"
                            }
                            lastError = "empty_uid"
                        } else {
                            lastError = "HTTP ${resp.code}/code=$code"
                        }
                    }
                } catch (e: Exception) {
                    lastError = e.javaClass.simpleName
                }
            }
        }
        null to lastError
    }

    suspend fun grantTokenWithDevice(
        uid: String,
        password: String,
        gopUrl: String,
        appVersion: String,
        device: GeneratedDeviceInfo,
        datadome: String,
        targetRegion: String = "BD",
        gopUrls: List<String> = emptyList()
    ): GrantTokenResult? = withContext(Dispatchers.IO) {
        val regUp = targetRegion.trim().uppercase().ifEmpty { "BD" }
        val countryCode = when (regUp) {
            "EUROPE" -> "GB"
            "NA", "SAC" -> "US"
            else -> regUp
        }
        val uidNum = uid.trim().toLongOrNull() ?: return@withContext null
        val payload = """{"client_id":100067,"client_secret":"${Constants.HEX_KEY}","client_type":2,"device_id":"${device.deviceId}","password":"$password","response_type":"token","uid":$uidNum}"""
        val ua = "GarenaMSDK/4.0.44(${device.model} ;${device.android};en;$countryCode;app $appVersion 2019118525;)"

        val urls = (listOf(gopUrl.trimEnd('/')) + gopUrls.map { it.trimEnd('/') } + listOf(
            DEFAULT_GOP_URL,
            "https://100067.connect.garena.com"
        )).filter { it.isNotBlank() }.distinct()
        val clients = buildDiverseClients(timeoutSec = 15L)

        for (base in urls) {
            val req = Request.Builder()
                .url("$base/api/v2/oauth/guest/token:grant")
                .header("User-Agent", ua)
                .header("Cookie", "datadome=$datadome")
                .header("Authorization", "Signature ${generateSignature(payload)}")
                .header("Accept", "application/json")
                .header("Content-Type", "application/json; charset=utf-8")
                .header("X-Device-Model", device.deviceName)
                .header("X-OS-Version", device.android)
                .header("X-Device-Id", device.deviceId)
                .post(payload.toRequestBody(mediaTypeJson))
                .build()

            for (client in clients) {
                try {
                    client.newCall(req).execute().use { resp ->
                        if (resp.code == 429) {
                            rateLimitPauseUntilMs = System.currentTimeMillis() + 5_000L
                            return@use
                        }
                        val text = resp.body?.string() ?: return@use
                        val json = JSONObject(text)
                        if (json.optInt("code", -1) == 0) {
                            val data = json.optJSONObject("data") ?: return@use
                            val at = data.optString("access_token")
                            val oid = data.optString("open_id")
                            val plat = data.opt("platform")?.toString()?.ifBlank { "4" } ?: "4"
                            if (at.isNotEmpty() && oid.isNotEmpty()) {
                                return@withContext GrantTokenResult(
                                    openId = oid,
                                    accessToken = at,
                                    platform = plat
                                )
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }
        null
    }

    /**
     * Exact token_grant matching RcGloryInd.py for IND bot runtime logins.
     */
    suspend fun grantTokenInd(
        uid: String,
        password: String,
        gopUrl: String,
        gameVersion: String
    ): GrantTokenResult? = withContext(Dispatchers.IO) {
        val uidNum = uid.trim().toLongOrNull() ?: return@withContext null
        val cleanBase = gopUrl.trimEnd('/').ifBlank { DEFAULT_GOP_URL }
        val payload = JSONObject().apply {
            put("uid", uidNum)
            put("password", password)
            put("client_id", 100067)
            put("client_secret", Constants.HEX_KEY)
            put("client_type", 2)
            put("response_type", "token")
        }.toString()
        val uaVer = gameVersion.ifBlank { DEFAULT_GAME_VERSION }
        val ua = "GarenaMSDK/4.0.42(SM-E135F ;Android 14;en;GB;app $uaVer 2019118332;)"
        val cookie = "datadome=r_6Nar6zkzjU9DZ80_BcBzTGD1sLITCVeLbgwXdYLmz9SW~xsbeOJvtqxJvnAYLj9nub2EaOljgQZs5fCIyz_~Ys1xo1tiPPm05gkNHZuAEnAc9PI~N9NV6XN9TKPyAy"

        val clients = buildDiverseClients(timeoutSec = 12L)
        for (base in listOf(cleanBase, DEFAULT_GOP_URL, "https://100067.connect.garena.com").distinct()) {
            val req = Request.Builder()
                .url("$base/api/v2/oauth/guest/token:grant")
                .header("User-Agent", ua)
                .header("Content-Type", "application/json; charset=utf-8")
                .header("Accept", "application/json")
                .header("Cookie", cookie)
                .post(payload.toRequestBody(mediaTypeJson))
                .build()
            for (client in clients) {
                try {
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use
                        val str = resp.body?.string() ?: return@use
                        val json = JSONObject(str)
                        if (json.optInt("code", -1) != 0) return@use
                        val data = json.optJSONObject("data") ?: return@use
                        val at = data.optString("access_token")
                        val oid = data.optString("open_id")
                        val plat = data.opt("platform")?.toString()?.ifBlank { "4" } ?: "4"
                        if (at.isNotEmpty() && oid.isNotEmpty()) {
                            return@withContext GrantTokenResult(oid, at, plat)
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }
        null
    }

    /**
     * Compatibility token-grant for existing saved accounts (Squad Restart / token expiry).
     */
    suspend fun grantToken(
        uid: String,
        password: String,
        gopUrl: String,
        appVersion: String
    ): Pair<String, String>? = withContext(Dispatchers.IO) {
        val cleanBase = gopUrl.trimEnd('/').ifBlank { DEFAULT_GOP_URL }
        val device = generateDeviceInfo(uid)
        val datadome = generateDatadome()

        for (base in listOf(cleanBase, DEFAULT_GOP_URL).distinct()) {
            grantTokenWithDevice(
                uid = uid,
                password = password,
                gopUrl = base,
                appVersion = appVersion.ifBlank { DEFAULT_GAME_VERSION },
                device = device,
                datadome = datadome,
                targetRegion = "BD"
            )?.let { res ->
                return@withContext res.openId to res.accessToken
            }
        }

        val banCodes = setOf(1013L, 1014L, 1015L, 10013L, 10014L, 10015L, 4026531857L)
        val banWords = listOf("ban", "suspend", "frozen", "freeze", "terminated", "blocked", "disabled", "restricted")
        for (base in listOf(cleanBase, DEFAULT_GOP_URL, "https://100067.connect.garena.com").distinct()) {
            repeat(3) { attempt ->
                try {
                    val formBody = FormBody.Builder()
                        .add("uid", uid.trim())
                        .add("password", password)
                        .add("response_type", "token")
                        .add("client_type", "2")
                        .add("client_secret", Constants.HEX_KEY)
                        .add("client_id", "100067")
                        .build()
                    val req = Request.Builder()
                        .url("$base/oauth/guest/token:grant")
                        .header("User-Agent", "Dalvik/2.1.0 (Linux; U; Android 12; ${device.model})")
                        .header("Accept", "application/json")
                        .post(formBody)
                        .build()
                    val grantClients = listOf(networkOptimizer.httpClient, networkOptimizer.http1Client, networkOptimizer.http1SystemClient)
                    val client = grantClients[attempt % grantClients.size]
                    client.newCall(req).execute().use { resp ->
                        if (resp.code == 403) return@withContext null
                        if (resp.code == 429) {
                            delay(1800L * (attempt + 1))
                            return@use
                        }
                        val str = resp.body?.string()
                        if (!str.isNullOrBlank()) {
                            val json = JSONObject(str)
                            val oid = json.optString("open_id")
                            val at = json.optString("access_token")
                            if (oid.isNotEmpty() && at.isNotEmpty()) return@withContext oid to at
                            val data = json.optJSONObject("data")
                            val dOid = data?.optString("open_id").orEmpty()
                            val dAt = data?.optString("access_token").orEmpty()
                            if (dOid.isNotEmpty() && dAt.isNotEmpty()) return@withContext dOid to dAt
                            val ec = json.optLong("error_code", json.optLong("code", json.optLong("errno", 0L)))
                            val em = (json.optString("error_message") + " " + json.optString("msg")).lowercase()
                            if (ec in banCodes || banWords.any { it in em }) return@withContext null
                        }
                    }
                } catch (_: Exception) {
                }
                delay(400L)
            }
        }
        null
    }

    private suspend fun majorRegister(
        releaseVersion: String,
        accessToken: String,
        openId: String,
        name: String,
        gameVersion: String,
        langCode: String,
        loginUrl: String = DEFAULT_LOGIN_URL
    ): Long? = withContext(Dispatchers.IO) {
        val oidBytes = openId.toByteArray(Charsets.UTF_8)
        val field14 = ByteArray(oidBytes.size) { i ->
            (oidBytes[i].toInt() xor Constants.KEYSTREAM[i % Constants.KEYSTREAM.size].toInt()).toByte()
        }
        val fields = linkedMapOf<Int, Any?>(
            1 to name,
            2 to accessToken,
            3 to openId,
            5 to 102000007,
            6 to 4,
            7 to 1,
            13 to 1,
            14 to field14,
            15 to langCode,
            16 to 1,
            20 to gameVersion,
            21 to 1,
            22 to GGRE_BYTES
        )
        val proto = CryptoProto.createProto(fields)
        val payload = CryptoProto.aesEncrypt(proto)

        val clients = buildDiverseClients(timeoutSec = 25L)
        val targetUrls = listOf(
            "${loginUrl.trimEnd('/')}/MajorRegister",
            "${DEFAULT_LOGIN_URL.trimEnd('/')}/MajorRegister",
            Constants.MAJOR_REG_URL
        ).distinct()

        for (targetUrl in targetUrls) {
            for (client in clients) {
                try {
                    val req = Request.Builder()
                        .url(targetUrl)
                        .header("Accept", "*/*")
                        .header("Authorization", "Bearer ")
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .header("ReleaseVersion", releaseVersion)
                        .header("User-Agent", Constants.UNITY_USER_AGENT)
                        .header("X-GA", "v1 1")
                        .header("X-GA-SV", (System.currentTimeMillis() / 1000L).toString())
                        .header("X-Unity-Version", Constants.UNITY_VERSION)
                        .post(payload.toRequestBody(mediaTypeForm))
                        .build()

                    client.newCall(req).execute().use { resp ->
                        val content = resp.body?.bytes() ?: return@use
                        if (!resp.isSuccessful || content.isEmpty()) return@use

                        for (off in intArrayOf(0, 64, 48, 32, 80, 16, 8, 96, 128)) {
                            if (off >= content.size) continue
                            val slice = if (off == 0) content else content.copyOfRange(off, content.size)
                            val rf = CryptoProto.decodeRawFieldsMulti(slice)
                            val accId = CryptoProto.getFirstVarint(rf, 3)
                            if (accId != null) return@withContext accId
                        }

                        if (content.size % 16 == 0) {
                            val decrypted = CryptoProto.aesDecryptOrNull(content)
                            if (decrypted != null) {
                                val rf = CryptoProto.decodeRawFieldsMulti(decrypted)
                                val accId = CryptoProto.getFirstVarint(rf, 3)
                                if (accId != null) return@withContext accId
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }
        null
    }

    fun genGetPayload(
        accessToken: String,
        openId: String,
        platform: String,
        version: String,
        langCode: String = "en",
        region: String = "BD",
        timeStr: String? = null
    ): Pair<ByteArray, ByteArray> = buildPayloads(
        accessToken = accessToken,
        openId = openId,
        platform = platform,
        version = version,
        langCode = langCode,
        region = region,
        timeStr = timeStr
    )

    /**
     * Compatibility builder for existing account re-login (used by RcGloryEngine).
     */
    fun buildMajorLoginPayload(
        accessToken: String,
        openId: String,
        serverTimeStr: String,
        region: String = "BD",
        uidSeed: String = ""
    ): ByteArray {
        val regUp = region.trim().uppercase().ifEmpty { "BD" }
        val langCode = REGION_LANG[regUp] ?: "rc_${regUp.lowercase()}"
        val ver = if (regUp == "IND") "2.133.21" else DEFAULT_GAME_VERSION
        return genGetPayload(
            accessToken = accessToken,
            openId = openId,
            platform = "4",
            version = ver,
            langCode = langCode,
            region = regUp,
            timeStr = serverTimeStr
        ).first
    }

    fun buildLoginDataPayload(
        accessToken: String,
        openId: String,
        serverTimeStr: String,
        region: String = "BD"
    ): ByteArray {
        val regUp = region.trim().uppercase().ifEmpty { "BD" }
        val langCode = REGION_LANG[regUp] ?: "rc_${regUp.lowercase()}"
        val ver = if (regUp == "IND") "2.133.21" else DEFAULT_GAME_VERSION
        return genGetPayload(
            accessToken = accessToken,
            openId = openId,
            platform = "4",
            version = ver,
            langCode = langCode,
            region = regUp,
            timeStr = serverTimeStr
        ).second
    }

    suspend fun sendMajorLogin(
        payload: ByteArray,
        syncTs: Long,
        loginHost: String = Constants.LOGIN_HOST,
        releaseVersion: String = DEFAULT_RELEASE_VERSION,
        maxRetries: Int = 4
    ): ByteArray? = withContext(Dispatchers.IO) {
        val cleanHost = loginHost.trim().removePrefix("https://").removePrefix("http://").trimEnd('/')
        val hosts = listOf(cleanHost, Constants.LOGIN_HOST).filter { it.isNotBlank() }.distinct()
        val clients = buildDiverseClients(timeoutSec = 14L)

        repeat(maxRetries) { attempt ->
            val host = hosts[attempt % hosts.size]
            val client = clients[attempt % clients.size]
            val url = "https://$host/MajorLogin"
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "*/*")
                    .header("Authorization", "Bearer ")
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("ReleaseVersion", releaseVersion)
                    .header("User-Agent", Constants.UNITY_USER_AGENT)
                    .header("X-GA", "v1 1")
                    .header("X-GA-SV", syncTs.toString())
                    .header("X-Unity-Version", Constants.UNITY_VERSION)
                    .post(payload.toRequestBody(mediaTypeForm))
                    .build()
                client.newCall(req).execute().use { resp ->
                    val bytes = resp.body?.bytes()
                    if (resp.isSuccessful && bytes != null && bytes.isNotEmpty()) {
                        return@withContext bytes
                    }
                }
            } catch (_: Exception) {
            }
            delay(Random.nextLong(220L, 480L))
        }
        null
    }

    fun extractMajorLogin(mlResp: ByteArray?): MajorLoginParsed? {
        if (mlResp == null || mlResp.isEmpty()) return null
        val offsets = if (mlResp.size > 64) {
            intArrayOf(64, 0, 48, 32, 16, 80)
        } else {
            intArrayOf(0, 48, 32, 16)
        }
        for (off in offsets) {
            if (off >= mlResp.size) continue
            val slice = if (off == 0) mlResp else mlResp.copyOfRange(off, mlResp.size)
            val rf = CryptoProto.decodeRawFieldsMulti(slice)
            val jb = CryptoProto.getFirstBytes(rf, 8)
            val kb = CryptoProto.getFirstBytes(rf, 22)
            val ib = CryptoProto.getFirstBytes(rf, 23)
            if (jb != null && jb.size > 20) {
                val urlStr = CryptoProto.getFirstString(rf, 10)?.trim()?.ifEmpty { null }
                val regStr = CryptoProto.getFirstString(rf, 2)?.trim()?.ifEmpty { null }
                val strongholdStr = CryptoProto.getFirstString(rf, 16)?.trim().orEmpty()
                val accId = CryptoProto.getFirstVarint(rf, 1)
                val srvTime = CryptoProto.getFirstVarint(rf, 21)
                val key = if (kb != null && kb.size >= 16) kb.copyOfRange(0, 16) else Constants.AES_KEY
                val iv = if (ib != null && ib.size >= 16) ib.copyOfRange(0, 16) else Constants.AES_IV
                return MajorLoginParsed(
                    accountId = accId,
                    region = regStr,
                    jwt = jb.toString(Charsets.UTF_8),
                    url = urlStr,
                    key = key,
                    iv = iv,
                    serverTime = srvTime,
                    strongholdRaw = strongholdStr
                )
            }
        }
        return null
    }

    suspend fun chooseRegion(
        region: String,
        jwt: String,
        loginUrl: String,
        syncTs: Long,
        relVer: String
    ): Int? = withContext(Dispatchers.IO) {
        if (jwt.isBlank()) return@withContext null
        val proto = CryptoProto.createProto(mapOf(1 to region.uppercase()))
        val payload = CryptoProto.aesEncrypt(proto)
        val urls = listOf(
            "${loginUrl.trimEnd('/')}/ChooseRegion",
            "${DEFAULT_LOGIN_URL.trimEnd('/')}/ChooseRegion"
        ).distinct()
        val clients = buildDiverseClients(timeoutSec = 14L)
        var lastCode: Int? = null

        for (attempt in 0 until 4) {
            val url = urls[attempt % urls.size]
            val client = clients[attempt % clients.size]
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("Accept-Encoding", "gzip")
                    .header("Authorization", "Bearer $jwt")
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("ReleaseVersion", relVer)
                    .header("User-Agent", Constants.UNITY_USER_AGENT)
                    .header("X-GA", "v1 1")
                    .header("X-GA-SV", syncTs.toString())
                    .header("X-Unity-Version", Constants.UNITY_VERSION)
                    .post(payload.toRequestBody(mediaTypeForm))
                    .build()
                client.newCall(req).execute().use { resp ->
                    lastCode = resp.code
                    if (resp.code == 200) return@withContext 200
                }
            } catch (_: Exception) {
            }
            delay(250L)
        }
        lastCode
    }

    suspend fun getLoginData(
        payload: ByteArray,
        jwt: String,
        serverUrl: String,
        syncTs: Long,
        relVer: String,
        region: String = "BD"
    ): LoginDataParsed? = withContext(Dispatchers.IO) {
        if (jwt.isBlank()) return@withContext null
        val isInd = region.trim().uppercase().let { it == "IND" || it == "IN" }
        val url = "${serverUrl.trimEnd('/')}/GetLoginData"
        val clients = listOf(
            networkOptimizer.fastHttpClient,
            networkOptimizer.http1Client,
            networkOptimizer.http1SystemClient,
            networkOptimizer.httpClient
        )
        for (attempt in clients.indices) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "*/*")
                    .header("Authorization", "Bearer $jwt")
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("ReleaseVersion", relVer)
                    .header("User-Agent", Constants.UNITY_USER_AGENT)
                    .header("X-GA", "v1 1")
                    .header("X-GA-SV", syncTs.toString())
                    .header("X-Unity-Version", Constants.UNITY_VERSION)
                    .post(payload.toRequestBody(mediaTypeForm))
                    .build()

                clients[attempt].newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val content = resp.body?.bytes() ?: return@use
                    var fallbackParsed: LoginDataParsed? = null
                    for (off in intArrayOf(0, 64, 48, 32, 16)) {
                        if (off >= content.size) continue
                        val slice = if (off == 0) content else content.copyOfRange(off, content.size)
                        val rf = CryptoProto.decodeRawFieldsMulti(slice)
                        if (rf.isEmpty()) continue
                        val lv = (CryptoProto.getFirstVarint(rf, 6) ?: 2L).toInt().coerceAtLeast(1)
                        val ex = CryptoProto.getFirstVarint(rf, 7) ?: 48L
                        val lk = (CryptoProto.getFirstVarint(rf, 8) ?: 0L).toInt().coerceAtLeast(0)
                        val nick = CryptoProto.getFirstString(rf, 4)?.trim()?.ifBlank { null }
                        val accId = CryptoProto.getFirstVarint(rf, 1) ?: CryptoProto.getFirstVarint(rf, 5)
                        val fAddrRaw = CryptoProto.getFirstString(rf, 14)?.trim()?.takeIf { ':' in it }
                        val iAddrRaw = CryptoProto.getFirstString(rf, 32)?.trim()?.takeIf { ':' in it }

                        val parsed = LoginDataParsed(
                            level = lv,
                            exp = ex,
                            likes = lk,
                            nickname = nick,
                            accountId = accId,
                            functionalAddrs = fAddrRaw ?: if (isInd) "" else Constants.DEFAULT_FUNCTIONAL_ADDR,
                            informationalAddrs = iAddrRaw ?: if (isInd) "" else Constants.DEFAULT_INFO_ADDR
                        )
                        if (rf.size >= 3) return@withContext parsed
                        if (fallbackParsed == null) fallbackParsed = parsed
                    }
                    if (fallbackParsed != null) return@withContext fallbackParsed
                }
            } catch (_: Exception) {
            }
            delay(200L)
        }
        null
    }

    private suspend fun createSingleGuestAccountDetailed(
        region: String,
        usedNames: Set<String>,
        vc: VersionConfig
    ): Pair<AccountCredentials?, String> {
        val regUp = region.trim().uppercase().ifEmpty { "BD" }
        val regionLang = REGION_LANG[regUp] ?: "rc_${regUp.lowercase()}"
        val cv = vc.remoteVersion.ifBlank { DEFAULT_GAME_VERSION }
        val rv = vc.releaseVersion.ifBlank { DEFAULT_RELEASE_VERSION }
        val lu = vc.loginUrl.ifBlank { DEFAULT_LOGIN_URL }
        val gop = vc.gopUrl.ifBlank { DEFAULT_GOP_URL }

        val password = generatePassword()
        var name = generateName(Constants.CALIB_P1)
        var guard = 0
        while (name in usedNames && guard < 15) {
            name = generateName(Constants.CALIB_P1)
            guard++
        }

        rateLimitRegister()
        val (regRes, regErr) = registerAccountDetailed(
            password = password,
            gopUrl = gop,
            appVersion = cv,
            targetRegion = regUp,
            gopUrls = vc.gopUrls
        )
        if (regRes == null) {
            return null to "register($regErr)"
        }

        val tok = grantTokenWithDevice(
            uid = regRes.uid,
            password = password,
            gopUrl = gop,
            appVersion = cv,
            device = regRes.device,
            datadome = regRes.datadome,
            targetRegion = regUp,
            gopUrls = vc.gopUrls
        ) ?: return null to "grant(uid=${regRes.uid})"

        val accountId = majorRegister(
            releaseVersion = rv,
            accessToken = tok.accessToken,
            openId = tok.openId,
            name = name,
            gameVersion = cv,
            langCode = regionLang,
            loginUrl = lu
        ) ?: return null to "major_reg(uid=${regRes.uid})"

        val (syncTs, _) = getReferenceTime()
        val loginHost = lu.removePrefix("https://").removePrefix("http://").substringBefore('/').ifBlank { Constants.LOGIN_HOST }

        var (mlp, ldp) = genGetPayload(
            accessToken = tok.accessToken,
            openId = tok.openId,
            platform = tok.platform,
            version = cv,
            langCode = regionLang,
            region = regUp
        )

        var ml = extractMajorLogin(sendMajorLogin(mlp, syncTs, loginHost, rv, maxRetries = 4))
            ?: return null to "login#1(uid=${regRes.uid})"
        var jwtToken = ml.jwt
        var serverUrl = ml.url
        var serverRegion = ml.region
        val normSrvRegion = serverRegion?.trim()?.uppercase()?.let { if (it == "IN") "IND" else it }

        if (serverUrl.isNullOrBlank() || (!normSrvRegion.isNullOrBlank() && normSrvRegion != regUp) || normSrvRegion.isNullOrBlank()) {
            val crStatus = chooseRegion(regUp, jwtToken, lu, syncTs, rv)
            if (crStatus != 200) {
                return null to "choose_region(http=$crStatus)"
            }

            val secondPayloads = genGetPayload(
                accessToken = tok.accessToken,
                openId = tok.openId,
                platform = tok.platform,
                version = cv,
                langCode = regionLang,
                region = regUp
            )
            val mlp2 = secondPayloads.first
            ldp = secondPayloads.second

            val ml2 = extractMajorLogin(sendMajorLogin(mlp2, syncTs, loginHost, rv, maxRetries = 4))
                ?: return null to "login#2(uid=${regRes.uid})"
            jwtToken = ml2.jwt
            serverUrl = ml2.url
            serverRegion = ml2.region
            if (serverUrl.isNullOrBlank()) {
                return null to "no_server_url(uid=${regRes.uid})"
            }
            ml = ml2
        }

        val rawFinal = serverRegion?.trim()?.uppercase()?.ifBlank { regUp } ?: regUp
        val finalRegion = if (rawFinal == "IN") "IND" else rawFinal
        if (finalRegion != regUp) {
            return null to "region_mismatch($finalRegion!=$regUp)"
        }

        val normServerUrl = normalizeServerUrl(serverUrl, finalRegion)
        val ld = getLoginData(ldp, jwtToken, normServerUrl, syncTs, rv, region = finalRegion)

        val level = ld?.level ?: 2
        val exp = ld?.exp ?: 48L
        val likes = ld?.likes ?: 0
        val finalNick = ld?.nickname?.takeIf { it.isNotBlank() } ?: name
        val fAddr = ld?.functionalAddrs?.takeIf { it.isNotBlank() }
            ?: if (finalRegion == "IND") "" else Constants.DEFAULT_FUNCTIONAL_ADDR
        val iAddr = ld?.informationalAddrs?.takeIf { it.isNotBlank() }
            ?: if (finalRegion == "IND") "" else Constants.DEFAULT_INFO_ADDR
        val srvTime = ml.serverTime ?: (System.currentTimeMillis() / 1000L)

        return AccountCredentials(
            uid = regRes.uid,
            password = password,
            accountId = accountId.toString(),
            nickname = finalNick,
            region = finalRegion,
            level = level,
            exp = exp,
            likes = likes,
            openId = tok.openId,
            accessToken = tok.accessToken,
            platform = tok.platform,
            token = jwtToken,
            serverTime = srvTime,
            aesAk = ml.key,
            ivI = ml.iv,
            functionalAddrs = fAddr,
            informationalAddrs = iAddr,
            releaseVersion = rv,
            clientVersion = if (finalRegion == "IND") cv else Constants.FALLBACK_CLIENT_VERSION,
            serverUrl = normServerUrl,
            loginHost = loginHost,
            loginPayloadData = ldp,
            strongholdRaw = ml.strongholdRaw,
            cachedAtMs = System.currentTimeMillis()
        ) to "ok"
    }

    suspend fun createGuestAccounts(
        count: Int = 4,
        region: String = "BD",
        isCancelled: () -> Boolean = { false },
        onProgress: (done: Int, total: Int, stageText: String) -> Unit
    ): List<AccountCredentials> = coroutineScope {
        val regUp = region.trim().uppercase().ifEmpty { "BD" }
        if (regUp !in VALID_SERVERS) {
            onProgress(0, count, "[ERR] Unsupported server region: $regUp")
            return@coroutineScope emptyList()
        }

        onProgress(0, count, "Resolving $regUp gateway config...")
        val vc = versionConfig(regUp)

        val bag = ArrayList<AccountCredentials>(count)
        val usedNames = HashSet<String>()
        val bagMutex = Mutex()
        val attemptsUsed = AtomicInteger(0)
        val maxAttempts = maxOf(count * 8, 24)
        val workers = count.coerceIn(1, GEN_THREADS)
        val lastFailureReason = java.util.concurrent.atomic.AtomicReference("")

        onProgress(0, count, "Guild Glory Account Pipeline Online -> Queue: $count | Server: $regUp")

        val jobs = (1..workers).map { _ ->
            async(Dispatchers.IO) {
                while (!isCancelled()) {
                    val attemptNo = attemptsUsed.incrementAndGet()
                    val snapshotNames: Set<String>
                    val alreadyDone: Int
                    bagMutex.withLock {
                        alreadyDone = bag.size
                        snapshotNames = usedNames.toSet()
                    }
                    if (alreadyDone >= count || attemptNo > maxAttempts) break

                    val failSuffix = lastFailureReason.get().takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                    onProgress(alreadyDone, count, "Generating guild bot ($alreadyDone/$count) [Attempt #$attemptNo$failSuffix]...")
                    val (acc, reason) = try {
                        createSingleGuestAccountDetailed(regUp, snapshotNames, vc)
                    } catch (e: Exception) {
                        null to (e.javaClass.simpleName ?: "err")
                    }
                    if (acc != null) {
                        lastFailureReason.set("")
                        val doneNow = bagMutex.withLock {
                            if (bag.size < count) {
                                usedNames.add(acc.nickname)
                                bag.add(acc)
                            }
                            bag.size
                        }
                        onProgress(doneNow, count, "Generated $doneNow/$count -> ${acc.nickname} (${acc.uid})")
                        if (doneNow >= count) break
                    } else {
                        lastFailureReason.set(reason)
                        val currentDone = bagMutex.withLock { bag.size }
                        onProgress(currentDone, count, "Retry [$attemptNo/$maxAttempts] -> $reason")
                        delay(1200L)
                    }
                }
            }
        }
        jobs.awaitAll()
        val finalReason = lastFailureReason.get()
        if (bag.size < count && finalReason.isNotBlank()) {
            onProgress(bag.size, count, "Incomplete (${bag.size}/$count): $finalReason")
        }
        bag.toList()
    }
}
