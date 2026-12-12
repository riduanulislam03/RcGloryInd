package com.example.core

object Constants {
    const val APP_NAME = "RC Glory Pro"
    const val APP_SUBTITLE = "OB55 · Local Host"
    const val HEX_KEY = "2ee44819e9b4598845141067b281621874d0d5d7af9d8f7e00c1e54715b7d1e3"
    val API_KEY: ByteArray = HEX_KEY.toByteArray(Charsets.UTF_8)

    val AES_KEY: ByteArray = byteArrayOf(
        89, 103, 38, 116, 99, 37, 68, 69, 117, 104, 54, 37, 90, 99, 94, 56
    )
    val AES_IV: ByteArray = byteArrayOf(
        54, 111, 121, 90, 68, 114, 50, 50, 69, 51, 121, 99, 104, 106, 77, 37
    )
    val KEYSTREAM: ByteArray = byteArrayOf(
        0x30, 0x30, 0x30, 0x32, 0x30, 0x31, 0x37, 0x30,
        0x30, 0x30, 0x30, 0x30, 0x32, 0x30, 0x31, 0x37,
        0x30, 0x30, 0x30, 0x30, 0x30, 0x32, 0x30, 0x31,
        0x37, 0x30, 0x30, 0x30, 0x30, 0x30, 0x32, 0x30
    )

    const val LOGIN_HOST = "loginbp.ppmainecoonghj.com"
    const val FALLBACK_LOGIN_URL = "https://loginbp.ppmainecoonghj.com"
    const val FALLBACK_GOP_URL = "https://ffmconnect.ppmainecoonghj.com"
    const val VERSION_CHECK_URL = "https://version.common.redflamenco.com/live/ver.php"
    const val MAJOR_REG_URL = "https://maruf-loginbp-v1.vercel.app/MajorRegister"
    const val PING_URL = "https://loginbp.ppmainecoonghj.com/Ping"

    const val FALLBACK_CLIENT_VERSION = "1.132.21"
    const val FALLBACK_APP_VERSION = "1.132.1"
    const val FALLBACK_RELEASE_VERSION = "OB55"
    const val UNITY_VERSION = "2018.4.12f1"
    const val UNITY_USER_AGENT = "UnityPlayer/2018.4.12f1 (UnityWebRequest/1.0, libcurl/8.5.0-DEV)"

    const val DEFAULT_FUNCTIONAL_ADDR = "202.81.106.94:39699"
    const val DEFAULT_INFO_ADDR = "202.81.106.13:39801"

    const val TOKEN_CACHE_TTL_SEC = 21600L
    const val START_MATCH_INTERVAL_SEC = 0.05
    const val NEW_MATCH_DELAY_MS = 5L
    const val MAX_CONCURRENT_MATCHES = 0
    const val MAX_MATCH_DURATION_SEC = 1500L
    const val MATCH_IDLE_TIMEOUT_SEC = 22.0
    const val EXP_REFRESH_INTERVAL_MS = 35000L
    const val EXP_REFRESH_AFTER_MATCH_DELAY_MS = 5000L
    const val NON_MATCH_RECONNECT_DELAY_MS = 15L
    const val BR_MODE_ID = 1
    const val BR_MAP_ID = 1
    const val MATCH_SEARCH_TIMEOUT_SEC = 22.0
    const val TEAM_WAIT_TIMEOUT_SEC = 18.0
    const val MATCH_WATCHDOG_CHECK_SEC = 6.0
    const val MAX_SEARCH_ATTEMPTS = 12
    const val PING_INTERVAL_MS = 20000L

    const val TEAM_SIZE = 4
    const val TEAM_BOTS = 4
    const val TEAM_INVITE_MAX_TIME_SEC = 16.0
    const val TEAM_HEARTBEAT_INTERVAL_MS = 450L
    const val TEAM_INVITE_CYCLE_WAIT_MS = 70L
    const val TEAM_READY_DELAY_MS = 30L
    const val TEAM_FINAL_WAIT_MS = 35L
    const val TEAM_MEMBER_START_DELAY_MS = 30L
    const val AUTO_MOVE_SPAWN_TIMEOUT_SEC = 15.0
    const val AUTO_MOVE_TICK_INTERVAL_MS = 160L
    const val AUTO_MOVE_DEFAULT_RTT = 45
    const val AUTO_MOVE_RUN_SPEED = 450.0
    const val AUTO_MOVE_TURN_PER_TICK = 18.0
    const val AUTO_MOVE_RADIUS = 2500.0
    val AUTO_MOVE_MSG_KEYS = intArrayOf(100, 101, 102, 103, 104, 105, 106, 107, 108, 109)

    const val MSG_UDP_HELLO = 1
    const val MSG_UDP_ACK = 2
    const val MSG_UDP_PING = 3
    const val MSG_RUDP_JOIN_MATCH = 100
    const val MSG_RUDP_PLAYER_JOIN = 101
    const val MSG_RUDP_MATCH_END = 103
    const val MSG_RUDP_DEAD = 107
    const val MSG_PLAYER_STATE_SYNC = 2001

    const val MAX_SQUADS_PER_GUILD = 13
    const val MAX_LOG_LINES = 250
    const val GROUP_LIFETIME_SEC = 1800L

    const val RC_LONG_BIO = "[b]Contact Admin: @riduanulƖslam03 ⌲Telegram"
    const val CALIB_P1 = "R\u1d04G\u029f\u1d0f\u0280\u028f" // RᴄGʟᴏʀʏ (length 7)
    const val CALIB_P2 = "RiduanCodex_RcGlory_"

    val SERVERS = listOf(
        "BD", "IND", "ID", "ME", "PK", "VN", "TH", "BR",
        "NA", "SG", "TW", "RU", "SAC", "US", "EUROPE"
    )

    val REGION_LANG = mapOf(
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

    val REGION_ALIASES = mapOf(
        "IND" to listOf("IND", "IN"),
        "BD" to listOf("BD"),
        "ID" to listOf("ID"),
        "PK" to listOf("PK"),
        "ME" to listOf("ME"),
        "VN" to listOf("VN"),
        "TH" to listOf("TH"),
        "TW" to listOf("TW"),
        "RU" to listOf("RU"),
        "SAC" to listOf("SAC"),
        "BR" to listOf("BR"),
        "NA" to listOf("NA"),
        "SG" to listOf("SG"),
        "US" to listOf("US"),
        "EUROPE" to listOf("EUROPE")
    )

    val REGION_ROTATION_LIST = listOf("ID", "SG", "TH", "MY", "VN", "PH")

    const val EQUIP_BODY_1 = "E99FFFD90468992B08E3BFDB08D3B9B9"
    const val EQUIP_BODY_2 = "10F87430DC6ACACA32FC2B4479723A74"
    const val EQUIP_BODY_3 = "EC91183DEF30AA26FAEF2BBBEB313789"
    const val EQUIP_BODY_4 = "5202F0D75CEC74F681E1F3307881D27258D940BB9881E9559B4D07CA4AA0C5D9700A7FC361C0A06EAF6E91C0E841C0C77512ACFFFC25047799087726B0427A88"
    const val EQUIP_BODY_5 = "F77E251D0B8C6860D2B99B0E287DE7FD"
    const val EQUIP_BODY_6 = "635439645789CC67F60E4E7209B791C3"
    const val EQUIP_BODY_7 = "CAF683222A25C7BEFEB51F59544DB313"
    const val EQUIP_BODY_8 = "ADC5827D0CA24022A802A9F2C529FD7D"
    const val EQUIP_BODY_9 = "A230C31BDAD89C7AA0EF786068997E07"

    val EQUIP_TASKS = listOf(
        Triple("ClaimFreshSigninRewards", EQUIP_BODY_1, false),
        Triple("GetStore", EQUIP_BODY_2, true),
        Triple("GiveAccountNewbieRoles", EQUIP_BODY_3, false),
        Triple("SelectPresetLoadout", EQUIP_BODY_4, false),
        Triple("ClaimAvatarProficiencyAward", EQUIP_BODY_5, false),
        Triple("ChooseHeadPic", EQUIP_BODY_6, false),
        Triple("ChooseEmote", EQUIP_BODY_7, false),
        Triple("ClaimFreshActivityRewards", EQUIP_BODY_8, false),
        Triple("ChooseBanner", EQUIP_BODY_9, false)
    )

    const val GGRE_HEX =
        "47475245010101006d020000b260ee08e1f86b4c57f9c70f86bba26ed5d1436bcf52e142db3249d905eded" +
        "757764991ca31a8373cdd26eab91b80f3f1f6f262f4f10b895d7b6937ddba30a27197453890e9da49373f736" +
        "c679b8254e2f8e1623e91084a5fdd5374fe478ff99e010834553fddeb0bec4018d142e49df9bb236675b67e8" +
        "52f92a43586f7a7d4d0d7a197a1d4da32714dab4d069ad53214e2c33b3877420a12459738c4c619cbd815fa8" +
        "78bbd104776bb3e1ac7818d5397b04a666ac57f682763ff2df31bc2f846ddc7904f3dce1bda0c4b01f9698e9" +
        "166f98c84f92640abe3f6317834a42e5c12573b46842c1a6ea8fe6ca9c006dca48a2087e1f983dfb5692771e" +
        "4a0b15b337ad669b1d08b40862b176bace5331b49a767375b1a8469012aa70a67b55fe71b72478201d0b3ac72" +
        "69c064c960361e92ee7ba8a42cc6b582bf9b965fb388fa9172ad44c4b073ac23c02080a6bcd106b691ffdf4c7" +
        "cf71e42f2063fcf196e9bddc5e85be1fe5048eb1b31b460efbb46d76195eef9904c4cba326f2e17ff51fec17" +
        "dd965aa06dadd4ab07d6966e4a7c38e8afd66dfde56c872bb87516a8f7313c797e4d80e5ad4a5f7afad95c1e" +
        "0449254adae052e71a3fb98399f93ab30848e0d23252dd45e6fd41bc5fa7303dfb846a8fd713a0032a0b0ae9" +
        "6dfba1bbe41d20abd8099e2cb7fccc329d25bd153029139ef05d090a5093ea557693c0a8d491395b8a23ca84" +
        "4b3887dd5dfc29ac06f4b9be87883a793211b973465e2644c4f5de02b8ab01571401203fc2740423826858cc" +
        "6da0194c195d27aac4ec4b9d23d506c1501d06440aca3fc180926d75d4a004d3dff21eb4ea1e8c86e6c96272" +
        "48eff953e1d192d5c8efc006a7e512388ef2ebdb72ee3ad42d719f28e8f994e12ebf4c79f2ffe3abd7408ccd" +
        "2236a7b89b2606247a732c10c4"

    const val BR_HEX =
        "080112800a0a010110013a110a044944433110aa011a064555524f50453a100a044944433210311a064555524f504540014a0801090a0b1219202758016291090a80013038384638324246303241393637363730323031303130303030303030303030303030313630303031303031353030303232324639374545453046303030303030343637363235313430303030303030303030303030303030303030303030303030303030303030303030303066663030303030303030636163666131366410241afb02735d5e571400024a775d45414d1a041b1c001f11010449715f4243481a001e1d071c1703004b1a4066785c524570735c51486775421b5c5a4c07504042685a63610816054e19025e75196001477c015165406370195f5547404e4550640103020f1304064863754268676c755f65576e40467e5f0a417a4701026d675d6e73670b1108495a4c6a0b78470b740065645e525a057258425f584a447d4e6759440c11044e7c596d7f4b625f7d04055a47505c4e1d6b5b4107447d7201057d7f0f14084e430457674f7e517d72015172415d027473577c4d615f79535256780911030f4d5e027a797f614165067806505d53777750475e75064257076500460817014e741e7e5078487e7a7c465e7669767153497064605a7376677773550d160148037e18675966787f4c42607a645f577e7b441b460776026b18685d0b110205490060020f70676175654674706671797f41067346677c4e06585e780f15074c57047b40517075415f6364027259674b5b0166407f7340600407770a22047a5d5c52300b3a0a167305067162727516134208312e3133302e3232480350015ae90403626253513635686e556f4e36416456324b796f566c636f477776484f624e56526c4d727073504b4f43654177616848494176795556497273743752737149734a7a786b3247525268377a2f637664626d504f6a73552f79626d38547a4c69586d2f474351696d494b53486833447955726f39515152756c34545350626d6d624b7949565937545671577059455372323646572f59624578507338514f706d317372785455736c30796a434144444d4f34616a654b615753366361496c554b4963797a494e396d52516f715277687939797257476d337a644345337a6a61436f492f5a585233656f65365a42647a64677654636b6b665733356e4d4c6a6a565072564b6433523172756174394e50514150724a5546627859696c4c5a3859707336654d5447666b6649793574666a526c314d4648706b51774c6373374439656378566c41636f374e664f6d2b30654756466c4434744478706771385533595973587645384842502f70666c767a737138316a32524f4d7857437556445442492f684735625462773166456e4249725162762b636144775147696f74554e316d4c4b77734379456f4766706746614251457645672b736a764c4c78704743334c304a5344532f74526169504354553344374e6249306547516651622f5a466f4c36455630775a324d6f583932414c572f5049752f56634663584e70596b356f7966326151416a536971486a2f363276354843644f525551303578754e6171795251625653704654303137655237675255636b4966366c6f447476342b514e4a4670766d74757077707774396a5a5974437a4b56743657726d6e36785837706658456251555434684f3758a201050803108703a201050804108103a20105080510c001a20105081d10cc01a2010408161078a20105080e10af01a201020815"

    const val BRR_14_1 = "088B823F5EADA61E020101000000000000130002001100014F7328B60F0000004676251400000000000000000000000000000000000000ff00000000cacfa16d"
    const val BRR_14_3 = "7e585b531407064e5c060f5c545605510454060e0f565a0855000f5700035a530501545107070f061109074b7d5c47424e1e061e091f1409034b0651787401576e46627e7d644e407464567f730e770f637c047f7f051506447b5a645670557f4279637f76515773704f597657585a5b565764410b115e59594c1e647e1a714642094a606a66470644425348544360134b7f4e400f6f7d705d426a1e410e0a150701447c7d404954417d7c43047e42537d64797c07467f780c5c6e0e797e0b140e4a460f6618536265196d0f7241625c4453437e5d4e1d7819574e44790c14044b1d704a5c70461740565e78586c404f455a5a03070f634e0640517f0a1b084b734f02707b5b4f79080300447a664575624c725b7d5552565b5c02051506004d060f475f4e737f7d5f0c677342414c7066536701705f70615d4c510f1b054b701a0652646507764e1d055e055f600257431957057013771c61070b150644504e7f50407c6e770763610345696871036442551d4b4c007f74720b1404064e49710113505e4479517a405363634a434207004e78014d5f784f700a15024a59444b5f7f5e5f5c774554435f1362705041547c6641190b6c6c4005"
    const val BRR_14_7 = "1c07444b420505050507161c627f716373697b5f547150535453"

    const val CREATE_TEAM_10_HEX = "01090a0b1219202729"
    const val CREATE_TEAM_14_1 = "08FBA33B4BABE2790205390333330000009700050092005F72697EB2134DCBB2467625142201040e38e848dc0e748c3f6aa04d81000000ff1113090dcacfa16d"
    const val CREATE_TEAM_21_HEX = "374f521955"

    const val ACCEPT_INVITE_4_HEX = "0107090a0b120f19202729"
    const val ACCEPT_INVITE_9_1 = "08FBA33B0522052002041B0222220007000C00010004000547E265AE1080779546762514110104076fa2e8770e748c3f6a68ed75000000ff08080500cacfa16d"
    const val ACCEPT_INVITE_24_URL = "https://dl-sg-production.freefiremobile.com/"

    const val CSOVERSEA_TAIL_HEX =
        "ca0163736f7665727365612e7374726f6e67686f6c642e66726565666972656d6f62696c652e636f6d3b302e30" +
        "2e302e303b33342e3132362e37362e34353b33342e38372e3137372e31343b33342e38372e3137302e323330" +
        "3b33352e3138352e3138332e3537000000000000010000000000000000000000000100000000000100000000030200"

    val OB55_MAP_RESOURCES: List<Map<Int, Any>> = listOf(
        mapOf(1 to 3, 2 to 394),
        mapOf(1 to 4, 2 to 391),
        mapOf(1 to 5, 2 to 192),
        mapOf(1 to 29, 2 to 204),
        mapOf(1 to 22, 2 to 120),
        mapOf(1 to 14, 2 to 175),
        mapOf(1 to 21)
    )

    val DEFAULT_GEN_USER_AGENTS = listOf(
        "GarenaMSDK/4.0.44(Redmi Note 12 Pro;Android 13;bn;BD;app 1.132.21 2019121229;)",
        "GarenaMSDK/4.0.44(Samsung SM-M135F;Android 13;bn;BD;app 1.132.21 2019121229;)",
        "GarenaMSDK/4.0.44(Realme RMX3630;Android 12;bn;BD;app 1.132.21 2019121229;)",
        "GarenaMSDK/4.0.44(Vivo V2149;Android 13;en;BD;app 1.132.21 2019121229;)",
        "GarenaMSDK/4.0.44(OnePlus CPH2411;Android 13;en;BD;app 1.132.21 2019121229;)"
    )

    data class DeviceProfile(
        val device: String,
        val carrier: String,
        val city: String,
        val gpu: String
    )

    val DEVICE_PROFILES = listOf(
        DeviceProfile("SM-S918B", "Jio", "Mumbai", "Adreno 740"),
        DeviceProfile("SM-S908B", "Airtel", "Delhi", "Adreno 730"),
        DeviceProfile("SM-S906B", "Vodafone", "Bangalore", "Adreno 730"),
        DeviceProfile("SM-S901B", "BSNL", "Hyderabad", "Adreno 730"),
        DeviceProfile("SM-S928B", "Jio", "Chennai", "Adreno 750"),
        DeviceProfile("SM-S921B", "Airtel", "Kolkata", "Adreno 750"),
        DeviceProfile("SM-S911B", "Vodafone", "Pune", "Adreno 740"),
        DeviceProfile("SM-G998B", "BSNL", "Ahmedabad", "Mali-G78"),
        DeviceProfile("SM-G991B", "Jio", "Jaipur", "Mali-G78"),
        DeviceProfile("OnePlus 11", "Airtel", "Rajkot", "Adreno 740"),
        DeviceProfile("OnePlus 10 Pro", "Vodafone", "Varanasi", "Adreno 730"),
        DeviceProfile("Xiaomi 13 Pro", "BSNL", "Amritsar", "Adreno 660"),
        DeviceProfile("Pixel 7 Pro", "Vodafone", "Bhubaneswar", "Mali-G78"),
        DeviceProfile("Pixel 7", "BSNL", "Chandigarh", "Mali-G78"),
        DeviceProfile("Nothing Phone 2", "BSNL", "Bikaner", "Adreno 730"),
        DeviceProfile("Realme GT 2 Pro", "BSNL", "Solapur", "Adreno 730"),
        DeviceProfile("iQOO 11", "BSNL", "Asansol", "Adreno 740")
    )

    fun getRegionClientUrl(region: String): String {
        val r = region.trim().uppercase()
        return when {
            r == "IND" || r == "IN" -> "https://clientbp.freefireind.in"
            r in setOf("BR", "US", "NA", "SAC") -> "https://client.us.freefiremobile.com"
            else -> "https://clientbp.ppmainecoonghj.com"
        }
    }

    fun normalizeServerUrl(url: String?, region: String = "BD"): String {
        val r = region.trim().uppercase()
        val u = (url ?: "").trim().trimEnd('/')
        if (r == "IND" || r == "IN") {
            if (u.isEmpty() || "client.ind.freefiremobile.com" in u || "ppmainecoonghj.com" in u) {
                return "https://clientbp.freefireind.in"
            }
        }
        return if (u.isNotEmpty()) u else getRegionClientUrl(r)
    }

    fun calibGenerateSlotTag(): String {
        val digits = buildString { repeat(5) { append((0..9).random()) } }
        return CALIB_P1 + digits
    }

    fun calibSanitizeTag(tag: String?): String {
        if (tag != null && tag.length == 12 && tag.startsWith(CALIB_P1) && tag.substring(7).all { it.isDigit() }) {
            return tag
        }
        return calibGenerateSlotTag()
    }

    fun calibDeriveSessionSecret(): String {
        val pool = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        return CALIB_P2 + buildString { repeat(8) { append(pool.random()) } }
    }

    fun formatSquadCountUpTimer(elapsedSec: Long): String {
        val clamped = elapsedSec.coerceIn(0L, GROUP_LIFETIME_SEC)
        val mins = clamped / 60L
        val secs = clamped % 60L
        return String.format(java.util.Locale.US, "%02d:%02d", mins, secs)
    }
}
