package com.example

import com.example.core.Constants
import com.example.core.CryptoProto
import org.junit.Assert.*
import org.junit.Test

/**
 * Local unit tests for RC Glory Pro protocol framing and profile parsing.
 */
class ExampleUnitTest {
  @Test
  fun decodeUdpPacket_recoversEndMatchFrameEvenOnCrcMismatch() {
    val key = ByteArray(16) { (it + 1).toByte() }
    val mask = "01234"
    val (ru, _) = CryptoProto.layoutsFromMask(mask)
    val needed = setOf(Constants.MSG_RUDP_MATCH_END, Constants.MSG_RUDP_DEAD)

    val pkt = CryptoProto.svFrame(
      msgKey = 104,
      layout = ru,
      so = 0,
      cmd = Constants.MSG_RUDP_MATCH_END,
      oid = 7,
      flags = 1,
      content = byteArrayOf(1, 2, 3, 4),
      key = key,
      encrypted = true
    )

    val decodedValid = CryptoProto.decodeUdpPacket(pkt, key, mask, needed)
    assertNotNull(decodedValid)
    assertEquals(Constants.MSG_RUDP_MATCH_END, decodedValid?.cmd)
    assertTrue(decodedValid?.crcOk == true)

    // Corrupt CRC byte only; decrypted OICQ payload should still be returned as fallback candidate
    val corruptedCrc = pkt.copyOf()
    corruptedCrc[1] = (corruptedCrc[1].toInt() xor 0x3F).toByte()
    val decodedFallback = CryptoProto.decodeUdpPacket(corruptedCrc, key, mask, needed)
    assertNotNull(decodedFallback)
    assertEquals(Constants.MSG_RUDP_MATCH_END, decodedFallback?.cmd)
    assertEquals(false, decodedFallback?.crcOk)
  }

  @Test
  fun getLoginDataProtoFields_parseLevelExpAndAddrsCorrectly() {
    val proto = CryptoProto.createProto(
      mapOf(
        1 to 12345678L,
        4 to "RcBotTest",
        6 to 18,
        7 to 42500L,
        8 to 9,
        14 to "202.81.106.94:39699",
        32 to "202.81.106.13:39801"
      )
    )
    val rf = CryptoProto.decodeRawFieldsMulti(proto)
    assertEquals(18L, CryptoProto.getFirstVarint(rf, 6))
    assertEquals(42500L, CryptoProto.getFirstVarint(rf, 7))
    assertEquals(9L, CryptoProto.getFirstVarint(rf, 8))
    assertEquals("RcBotTest", CryptoProto.getFirstString(rf, 4))
    assertEquals("202.81.106.94:39699", CryptoProto.getFirstString(rf, 14))
    assertEquals("202.81.106.13:39801", CryptoProto.getFirstString(rf, 32))
  }

  @Test
  fun decodeUdpPacket_decodesNonRudp2001StateSyncAndDead107() {
    val key = ByteArray(16) { (it + 3).toByte() }
    val mask = "01234"
    val (ru, nr) = CryptoProto.layoutsFromMask(mask)
    val needed = setOf(
      Constants.MSG_UDP_HELLO,
      Constants.MSG_UDP_ACK,
      Constants.MSG_UDP_PING,
      Constants.MSG_RUDP_JOIN_MATCH,
      Constants.MSG_RUDP_PLAYER_JOIN,
      Constants.MSG_RUDP_MATCH_END,
      Constants.MSG_RUDP_DEAD,
      Constants.MSG_PLAYER_STATE_SYNC
    )

    val stateBody = ByteArray(18).apply {
      this[0] = 0
      this[1] = 2
      this[2] = 7
      for (i in 3 until 18) this[i] = 1
    }
    val pkt2001 = CryptoProto.svFrame(
      msgKey = 100,
      layout = nr,
      so = 0,
      cmd = Constants.MSG_PLAYER_STATE_SYNC,
      oid = null,
      flags = 0,
      content = stateBody,
      key = key,
      encrypted = false
    )
    val dec2001 = CryptoProto.decodeUdpPacket(pkt2001, key, mask, needed)
    assertNotNull(dec2001)
    assertEquals("nonRUDP", dec2001?.kind)
    assertEquals(Constants.MSG_PLAYER_STATE_SYNC, dec2001?.cmd)
    assertTrue((dec2001?.content?.size ?: 0) >= 16)

    val pktDead = CryptoProto.svFrame(
      msgKey = 104,
      layout = ru,
      so = 0,
      cmd = Constants.MSG_RUDP_DEAD,
      oid = 19,
      flags = 1,
      content = byteArrayOf(1, 0),
      key = key,
      encrypted = true
    )
    val decDead = CryptoProto.decodeUdpPacket(pktDead, key, mask, needed)
    assertNotNull(decDead)
    assertEquals("RUDP", decDead?.kind)
    assertEquals(Constants.MSG_RUDP_DEAD, decDead?.cmd)
    assertEquals(19, decDead?.orderId)
  }

  @Test
  fun aesDecryptOrNull_roundTripsProtobufPayload() {
    val original = CryptoProto.createProto(mapOf(3 to 987654321L, 15 to "rc_bd"))
    val encrypted = CryptoProto.aesEncrypt(original)
    val decrypted = CryptoProto.aesDecryptOrNull(encrypted)
    assertNotNull(decrypted)
    val rf = CryptoProto.decodeRawFieldsMulti(decrypted!!)
    assertEquals(987654321L, CryptoProto.getFirstVarint(rf, 3))
    assertEquals("rc_bd", CryptoProto.getFirstString(rf, 15))
  }

  @Test
  fun accountGenerator_buildPayloads_producesDistinctBdAndIndPayloads() {
    val (bdMlp, bdLdp) = com.example.engine.AccountGenerator.buildPayloads(
      accessToken = "tok_test_123",
      openId = "oid_test_123",
      platform = "4",
      version = "1.132.1",
      langCode = "rc_bd",
      region = "BD"
    )
    assertTrue(bdMlp.isNotEmpty() && bdMlp.size % 16 == 0)
    assertTrue(bdLdp.isNotEmpty() && bdLdp.size % 16 == 0)
    assertFalse(bdMlp.contentEquals(bdLdp))

    val bdMajorDec = CryptoProto.decodeRawFieldsMulti(CryptoProto.aesDecryptOrNull(bdMlp)!!)
    assertEquals("4", CryptoProto.getFirstString(bdMajorDec, 99))
    assertEquals("BD", CryptoProto.getFirstString(bdMajorDec, 26))

    val bdLoginDec = CryptoProto.decodeRawFieldsMulti(CryptoProto.aesDecryptOrNull(bdLdp)!!)
    assertEquals("0", CryptoProto.getFirstString(bdLoginDec, 99))
    assertEquals("Dhaka", CryptoProto.getFirstString(bdLoginDec, 90))

    val (indMlp, indLdp) = com.example.engine.AccountGenerator.buildPayloads(
      accessToken = "tok_test_456",
      openId = "oid_test_456",
      platform = "4",
      version = "1.132.1",
      langCode = "rc_ind",
      region = "IND",
      timeStr = "2026-12-11 10:00:00"
    )
    assertTrue(indMlp.isNotEmpty() && indMlp.size % 16 == 0)
    assertTrue(indLdp.isNotEmpty() && indLdp.size % 16 == 0)
    assertFalse(indMlp.contentEquals(indLdp))

    val indMajorDec = CryptoProto.decodeRawFieldsMulti(CryptoProto.aesDecryptOrNull(indMlp)!!)
    assertEquals("samsung SM-E135F", CryptoProto.getFirstString(indMajorDec, 25))
    assertEquals("android", CryptoProto.getFirstString(indMajorDec, 93))

    val indLoginDec = CryptoProto.decodeRawFieldsMulti(CryptoProto.aesDecryptOrNull(indLdp)!!)
    assertEquals(1L, CryptoProto.getFirstVarint(indLoginDec, 5))
    assertEquals("1.132.1", CryptoProto.getFirstString(indLoginDec, 7))
    assertEquals("motorola moto g54 5G", CryptoProto.getFirstString(indLoginDec, 25))
    assertEquals("IND", CryptoProto.getFirstString(indLoginDec, 26))
    assertEquals("Jabalpur", CryptoProto.getFirstString(indLoginDec, 90))
    assertEquals("android", CryptoProto.getFirstString(indLoginDec, 93))
  }

  @Test
  fun accountGenerator_buildIndRuntimeLoginPayload_matchesFreeFireMaxSchema() {
    val devId = "Google|11111111-2222-3333-4444-555555555555"
    val enc = com.example.engine.AccountGenerator.buildIndRuntimeLoginPayload(
      accessToken = "ind_tok",
      openId = "ind_oid",
      deviceId = devId,
      timeStr = "2026-12-11 10:00:00"
    )
    assertTrue(enc.isNotEmpty() && enc.size % 16 == 0)
    val dec = CryptoProto.decodeRawFieldsMulti(CryptoProto.aesDecryptOrNull(enc)!!)
    assertEquals(4L, CryptoProto.getFirstVarint(dec, 5))
    assertEquals("2.133.21", CryptoProto.getFirstString(dec, 7))
    assertEquals(devId, CryptoProto.getFirstString(dec, 19))
    assertEquals("hi", CryptoProto.getFirstString(dec, 21))
    assertEquals("samsung SM-G998B", CryptoProto.getFirstString(dec, 25))
    assertEquals("IND", CryptoProto.getFirstString(dec, 26))
    assertEquals("android_max", CryptoProto.getFirstString(dec, 93))
  }

  @Test
  fun cryptoProto_indUdpCodecAndSyncHelpers_roundTripCleanly() {
    val key = ByteArray(16) { (it + 7).toByte() }
    val order = CryptoProto.parseIndOrderMask("40231")
    assertArrayEquals(intArrayOf(4, 0, 2, 3, 1), order)

    val hello = CryptoProto.buildIndHelloPacket(987654321L, "3186", key, order)
    val decHello = CryptoProto.decodeIndUdp(hello, key, order)
    assertNotNull(decHello)
    assertEquals(1, decHello?.cmd)
    assertTrue(decHello?.reliable == true)
    assertEquals(1, decHello?.flags)
    val bodyStr = String(decHello!!.body.copyOfRange(4, decHello.body.size - 9), Charsets.UTF_8)
    assertEquals("987654321_3186", bodyStr)

    val raw448 = CryptoProto.encodeIndUdp(
      cmd = 448,
      so = 2,
      oid = 1,
      flags = 1,
      body = "ind-match".toByteArray(Charsets.UTF_8),
      key = key,
      order = order
    )
    val dec448 = CryptoProto.decodeIndUdp(raw448, key, order)
    assertNotNull(dec448)
    assertEquals(448, dec448?.cmd)
    assertEquals(1, dec448?.orderId)
    assertEquals("ind-match", String(dec448!!.body, Charsets.UTF_8))

    val syncBody = CryptoProto.buildIndSyncTimeAck(123456L) + byteArrayOf(3)
    val parsedSync = CryptoProto.decodeIndServerTime(syncBody)
    assertNotNull(parsedSync)
    assertEquals(123456L, parsedSync?.first)
    assertEquals(3, parsedSync?.second)
    assertTrue(CryptoProto.buildIndPingBody(500L).isNotEmpty())
  }

  @Test
  fun cryptoProto_indPackets_useExpectedPrefixesAndProtocols() {
    val key = ByteArray(16) { (it + 5).toByte() }
    val iv = ByteArray(16) { (it + 9).toByte() }

    val indOnline = CryptoProto.buildTcpStartupPacket(123456L, "tok", 1700000000L, key, iv, "IND", "OnLine")
    val indChat = CryptoProto.buildTcpStartupPacket(123456L, "tok", 1700000000L, key, iv, "IND", "ChaT")
    assertTrue(indOnline.startsWith("7724"))
    assertTrue(indChat.startsWith("7724"))

    val bdOnline = CryptoProto.buildTcpStartupPacket(123456L, "tok", 1700000000L, key, iv, "BD", "OnLine")
    val bdChat = CryptoProto.buildTcpStartupPacket(123456L, "tok", 1700000000L, key, iv, "BD", "ChaT")
    assertTrue(bdOnline.startsWith("7219"))
    assertTrue(bdChat.startsWith("9219"))

    assertArrayEquals(byteArrayOf(0x02, 0x19), CryptoProto.keepAliveBytes("IND"))
    assertArrayEquals(byteArrayOf(0x02, 0x19), CryptoProto.keepAliveBytes("BD"))
    assertArrayEquals(byteArrayOf(0x02, 0x15), CryptoProto.keepAliveBytes("ME"))

    val createInd = CryptoProto.createTeamPacket(key, iv, "IND", "2.133.21")
    val acceptInd = CryptoProto.acceptTeamInvitePacket(111111L, "999", key, iv, "IND", "2.133.21")
    val startInd = CryptoProto.startMatchTeamPacket(111111L, key, iv, "IND")
    val brInd = CryptoProto.startGameBattleRoyalePacket("IND", "2.133.21", key, iv)
    assertEquals(0x05, createInd[0].toInt() and 0xFF)
    assertEquals(0x24, createInd[1].toInt() and 0xFF)
    assertEquals(0x05, acceptInd[0].toInt() and 0xFF)
    assertEquals(0x24, acceptInd[1].toInt() and 0xFF)
    assertEquals(0x05, startInd[0].toInt() and 0xFF)
    assertEquals(0x24, startInd[1].toInt() and 0xFF)
    assertEquals(0x03, brInd[0].toInt() and 0xFF)
    assertEquals(0x24, brInd[1].toInt() and 0xFF)
    assertEquals(0x00, brInd[2].toInt() and 0xFF)

    val createBd = CryptoProto.createTeamPacket(key, iv, "BD", Constants.FALLBACK_CLIENT_VERSION)
    val brBd = CryptoProto.startGameBattleRoyalePacket("BD", Constants.FALLBACK_CLIENT_VERSION, key, iv)
    assertEquals(0x05, createBd[0].toInt() and 0xFF)
    assertEquals(0x19, createBd[1].toInt() and 0xFF)
    assertEquals(0x03, brBd[0].toInt() and 0xFF)
    assertEquals(0x19, brBd[1].toInt() and 0xFF)

    val udpKeyHex = key.joinToString("") { "%02x".format(it) }
    val (procHex, loadHex) = CryptoProto.buildMatchStartupPackets(
      token = "A".repeat(900),
      udpKeyHex = udpKeyHex,
      matchCode = "01234",
      accountId = 987654321L,
      blockVal = 1234567890L,
      serverIp = "34.126.76.45:10010",
      region = "IND",
      clientVersion = "2.133.21",
      strongholdRaw = "csoversea.stronghold.freefiremobile.com;0.0.0.0;34.126.76.45",
      gameMode = 1,
      mapId = 1
    )
    assertTrue(procHex.isNotEmpty() && procHex.length % 2 == 0)
    assertTrue(loadHex.isNotEmpty() && loadHex.length % 2 == 0)
  }

  @Test
  fun updateManager_computeVersionMismatch_supportsCodeAndNameBumps() {
    assertFalse(com.example.core.UpdateManager.computeVersionMismatch(1, "1.0", 1, "1.0"))
    assertTrue(com.example.core.UpdateManager.computeVersionMismatch(2, "1.0", 1, "1.0"))
    assertTrue(com.example.core.UpdateManager.computeVersionMismatch(1, "1.0.1", 1, "1.0"))
    assertTrue(com.example.core.UpdateManager.computeVersionMismatch(2, "1.2.0", 2, "1.1.0"))
    assertFalse(com.example.core.UpdateManager.computeVersionMismatch(2, "1.1.0", 2, "1.1.0"))
    val usageDefault = com.example.core.UserUsageState()
    assertEquals("", usageDefault.lastSyncError)
    assertFalse(usageDefault.syncedWithPanel)
  }

  @Test
  fun constants_formatSquadCountUpTimer_countsUpZeroToThirtyMinutes() {
    assertEquals("00:00", Constants.formatSquadCountUpTimer(-5L))
    assertEquals("00:00", Constants.formatSquadCountUpTimer(0L))
    assertEquals("00:59", Constants.formatSquadCountUpTimer(59L))
    assertEquals("02:05", Constants.formatSquadCountUpTimer(125L))
    assertEquals("30:00", Constants.formatSquadCountUpTimer(Constants.GROUP_LIFETIME_SEC))
    assertEquals("30:00", Constants.formatSquadCountUpTimer(Constants.GROUP_LIFETIME_SEC + 900L))
  }

  @Test
  fun botStatus_displayLabel_returnsExpectedLabels() {
    assertEquals("Online", com.example.data.BotStatus.ONLINE.displayLabel())
    assertEquals("Offline", com.example.data.BotStatus.OFFLINE.displayLabel())
    assertEquals("Matchmaking", com.example.data.BotStatus.SEARCHING.displayLabel())
    assertEquals("In Team", com.example.data.BotStatus.IN_TEAM.displayLabel())
    assertEquals("In Match", com.example.data.BotStatus.IN_MATCH.displayLabel())
    assertEquals("Connecting", com.example.data.BotStatus.CONNECTING.displayLabel())
    assertEquals("Paused", com.example.data.BotStatus.PAUSED.displayLabel())
    assertEquals("Offline", com.example.data.BotStatus.ERROR.displayLabel())
  }

  @Test
  fun rcGloryEngine_shouldTriggerMatchWatchdog_respects60sTimeoutCooldownAndPause() {
    val startMs = 1_000_000L
    assertFalse(
      com.example.engine.RcGloryEngine.shouldTriggerMatchWatchdog(
        isPaused = false,
        deleted = false,
        nowMs = startMs + 59_999L,
        lastMatchStartedAtMs = startMs,
        lastRecoveryAtMs = 0L
      )
    )
    assertTrue(
      com.example.engine.RcGloryEngine.shouldTriggerMatchWatchdog(
        isPaused = false,
        deleted = false,
        nowMs = startMs + 60_000L,
        lastMatchStartedAtMs = startMs,
        lastRecoveryAtMs = 0L
      )
    )
    assertFalse(
      com.example.engine.RcGloryEngine.shouldTriggerMatchWatchdog(
        isPaused = true,
        deleted = false,
        nowMs = startMs + 120_000L,
        lastMatchStartedAtMs = startMs,
        lastRecoveryAtMs = 0L
      )
    )
    assertFalse(
      com.example.engine.RcGloryEngine.shouldTriggerMatchWatchdog(
        isPaused = false,
        deleted = true,
        nowMs = startMs + 120_000L,
        lastMatchStartedAtMs = startMs,
        lastRecoveryAtMs = 0L
      )
    )
    assertFalse(
      com.example.engine.RcGloryEngine.shouldTriggerMatchWatchdog(
        isPaused = false,
        deleted = false,
        nowMs = startMs + 70_000L,
        lastMatchStartedAtMs = startMs,
        lastRecoveryAtMs = startMs + 50_000L
      )
    )
    assertTrue(
      com.example.engine.RcGloryEngine.shouldTriggerMatchWatchdog(
        isPaused = false,
        deleted = false,
        nowMs = startMs + 90_000L,
        lastMatchStartedAtMs = startMs,
        lastRecoveryAtMs = startMs + 50_000L
      )
    )
  }

  @Test
  fun rcGloryEngine_pausePreservesRunningMatchesAndBlocksNewOnes() {
    // Pausing must NOT abort already-started background matches; only group deletion aborts them
    assertFalse(com.example.engine.RcGloryEngine.shouldAbortRunningMatch(groupDeleted = false))
    assertTrue(com.example.engine.RcGloryEngine.shouldAbortRunningMatch(groupDeleted = true))

    // New matches are strictly blocked when bot or group is paused or deleted
    assertTrue(
      com.example.engine.RcGloryEngine.shouldStartNewMatch(
        botPaused = false,
        groupPaused = false,
        groupDeleted = false
      )
    )
    assertFalse(
      com.example.engine.RcGloryEngine.shouldStartNewMatch(
        botPaused = true,
        groupPaused = false,
        groupDeleted = false
      )
    )
    assertFalse(
      com.example.engine.RcGloryEngine.shouldStartNewMatch(
        botPaused = false,
        groupPaused = true,
        groupDeleted = false
      )
    )
    assertFalse(
      com.example.engine.RcGloryEngine.shouldStartNewMatch(
        botPaused = false,
        groupPaused = false,
        groupDeleted = true
      )
    )
  }

  @Test
  fun cryptoProto_hardenedParsing_handlesMalformedMasksHexAndShortIndUdp() {
    // Odd-length and invalid hex must never throw StringIndexOutOfBoundsException
    val oddBytes = with(CryptoProto) { "abc".hexToBytes() }
    assertEquals(1, oddBytes.size)
    assertEquals(0xAB.toByte(), oddBytes[0])
    assertEquals(0, with(CryptoProto) { "zzzz".hexToBytes() }.size)

    // Invalid masks must safely fall back to [0, 1, 2, 3, 4] without throwing
    val (ruBad, nrBad) = CryptoProto.layoutsFromMask("bad-9")
    assertArrayEquals(intArrayOf(0, 1, 2, 3, 4), ruBad)
    assertArrayEquals(intArrayOf(0, 1, 3, 4), nrBad)

    // Empty/bad matchCode in buildMatchStartupPackets must not crash
    val key = ByteArray(16) { (it + 1).toByte() }
    val keyHex = key.joinToString("") { "%02x".format(it) }
    val (pHex, lHex) = CryptoProto.buildMatchStartupPackets(
      token = "tok123",
      udpKeyHex = keyHex,
      matchCode = "invalid!",
      accountId = 12345L,
      blockVal = 999L,
      serverIp = "1.2.3.4:10001",
      region = "BD"
    )
    assertTrue(pHex.isNotEmpty() && lHex.isNotEmpty())

    // IND 8-byte encrypted payload (1 TEA block) must decode instead of being rejected by >= 16 check
    val order = CryptoProto.parseIndOrderMask("01234")
    val shortPlain = ByteArray(8)
    val shortEnc = CryptoProto.teaCbcEncrypt(shortPlain, key)
    val k = key[0].toInt() and 0xFF
    val kk = (k or (k shl 8)) and 0xFFFF
    val pkt = ByteArray(10 + shortEnc.size)
    pkt[0] = 95.toByte()
    pkt[2] = (2 xor k).toByte()
    val cmdXor = 2000 xor kk
    pkt[3] = (cmdXor and 0xFF).toByte()
    pkt[4] = ((cmdXor ushr 8) and 0xFF).toByte()
    val oidXor = 1 xor kk
    pkt[5] = (oidXor and 0xFF).toByte()
    pkt[6] = ((oidXor ushr 8) and 0xFF).toByte()
    pkt[7] = (1 xor k).toByte()
    val lenXor = shortEnc.size xor kk
    pkt[8] = (lenXor and 0xFF).toByte()
    pkt[9] = ((lenXor ushr 8) and 0xFF).toByte()
    System.arraycopy(shortEnc, 0, pkt, 10, shortEnc.size)
    pkt[1] = (CryptoProto.crc7Buff(0, pkt, 2, pkt.size) and 127).toByte()

    val decShort = CryptoProto.decodeIndUdp(pkt, key, order)
    assertNotNull(decShort)
    assertEquals(2000, decShort?.cmd)

    // Truncated IND packet must safely return null instead of throwing
    assertNull(CryptoProto.decodeIndUdp(pkt.copyOfRange(0, 6), key, order))
  }
}
