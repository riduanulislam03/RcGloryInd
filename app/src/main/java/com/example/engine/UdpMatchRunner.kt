package com.example.engine

import com.example.core.Constants
import com.example.core.CryptoProto
import com.example.core.CryptoProto.hexToBytes
import com.example.core.NetworkOptimizer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.PortUnreachableException
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.DatagramChannel
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

class MoveState {
    val sessionStartMs: Long = System.currentTimeMillis()
    @Volatile var slot: Int? = null
    @Volatile var serverPos: DoubleArray? = null
    @Volatile var serverPhysxState: Int? = null
    @Volatile var serverVelY: Long = 0L
    @Volatile var serverUpdateSeq: Int = 0
    @Volatile var pendingAck: Int? = null
    @Volatile var rttMs: Int? = null
    val pingSent = ConcurrentHashMap<Long, Long>()

    fun onServerFrame(frame: CryptoProto.DecodedUdpFrame, onRtt: ((Int) -> Unit)? = null) {
        if (frame.kind == "RUDP" && frame.orderId != null) {
            val oid = frame.orderId
            val prev = pendingAck
            if (prev == null || ((oid - prev) and 0xFFFF) < 32768) {
                pendingAck = oid
            }
        }
        when (frame.cmd) {
            Constants.MSG_PLAYER_STATE_SYNC -> onOwnState(frame.content)
            Constants.MSG_UDP_PING -> {
                if (frame.content.size >= 4) {
                    val bb = ByteBuffer.wrap(frame.content, 0, 4).order(ByteOrder.LITTLE_ENDIAN)
                    val key = bb.int.toLong() and 0xFFFFFFFFL
                    val sentAt = pingSent.remove(key)
                    if (sentAt != null) {
                        val rtt = (System.currentTimeMillis() - sentAt).toInt().coerceAtLeast(1)
                        rttMs = rtt
                        onRtt?.invoke(rtt)
                    }
                }
            }
        }
    }

    private fun onOwnState(content: ByteArray) {
        if (content.size < 16 || content[0].toInt() != 0 || content[1].toInt() != 2) return
        val v = CryptoProto.readVarints(content)
        if (v.size < 16 || v[0] != 0L || v[1] != 2L) return
        slot = v[2].toInt()
        serverPos = doubleArrayOf(
            CryptoProto.zigzagDecode(v[3]).toDouble(),
            CryptoProto.zigzagDecode(v[4]).toDouble(),
            CryptoProto.zigzagDecode(v[5]).toDouble()
        )
        serverVelY = CryptoProto.zigzagDecode(v[12])
        serverPhysxState = v[14].toInt()
        serverUpdateSeq++
    }
}

class UdpMatchRunner(private val networkOptimizer: NetworkOptimizer) {

    private val procStartMs = System.currentTimeMillis()
    private val liveUdpGames = AtomicInteger(0)

    private val neededCmds = setOf(
        Constants.MSG_UDP_HELLO,
        Constants.MSG_UDP_ACK,
        Constants.MSG_UDP_PING,
        Constants.MSG_RUDP_JOIN_MATCH,
        Constants.MSG_RUDP_PLAYER_JOIN,
        Constants.MSG_RUDP_MATCH_END,
        Constants.MSG_RUDP_DEAD,
        Constants.MSG_PLAYER_STATE_SYNC
    )

    // Single shared non-blocking NIO UDP reactor (zero thread explosion even with 300+ concurrent matches)
    private val reactorSelector: Selector by lazy { Selector.open() }
    private val pendingRegistrations = ConcurrentLinkedQueue<UdpSession>()
    private val pendingCloses = ConcurrentLinkedQueue<UdpSession>()
    private val reactorStarted = AtomicBoolean(false)

    private inner class UdpSession(
        val channel: DatagramChannel,
        val targetAddr: InetSocketAddress,
        val udpKeyBytes: ByteArray,
        val matchCode: String,
        val nrMask: IntArray,
        val matchIndex: Int,
        val startMs: Long,
        val moveState: MoveState,
        val onLog: (String, String) -> Unit
    ) {
        val writeLock = Any()
        val stopped = AtomicBoolean(false)
        val lastActivityMs = AtomicLong(System.currentTimeMillis())
        val consecutiveResets = AtomicInteger(0)
        val readyToSendSignal = CompletableDeferred<Unit>()
        val matchEndSignal = CompletableDeferred<Unit>()

        @Volatile var lastSenderAddr: InetSocketAddress? = null
        @Volatile var selectionKey: SelectionKey? = null
        @Volatile var ackState: String = "waiting_for_hello_reply"
        @Volatile var joinMatchRcv: Boolean = false
        @Volatile var completed: Boolean = false

        @Volatile var closeReason: String = ""

        fun sendBytes(bytes: ByteArray) {
            if (stopped.get() || !channel.isOpen) return
            try {
                synchronized(writeLock) {
                    if (!channel.isOpen) return
                    val buf = ByteBuffer.wrap(bytes)
                    val dest = lastSenderAddr ?: targetAddr
                    channel.send(buf, dest)
                    networkOptimizer.recordPacketSent()
                }
            } catch (_: PortUnreachableException) {
                handleReadReset(this)
            } catch (_: IOException) {
                handleReadReset(this)
            }
        }

        fun finish(isCompleted: Boolean) {
            if (isCompleted) completed = true
            stopped.set(true)
            readyToSendSignal.complete(Unit)
            matchEndSignal.complete(Unit)
        }

        fun onDatagram(data: ByteArray) {
            networkOptimizer.recordPacketReceived()
            lastActivityMs.set(System.currentTimeMillis())
            consecutiveResets.set(0)

            val frame = CryptoProto.decodeUdpPacket(data, udpKeyBytes, matchCode, neededCmds) ?: return
            moveState.onServerFrame(frame) { rtt ->
                networkOptimizer.recordPingRtt(rtt.toLong())
            }
            val cmd = frame.cmd
            if (cmd == Constants.MSG_RUDP_MATCH_END || cmd == Constants.MSG_RUDP_DEAD) {
                onLog("success", "[MATCH #$matchIndex] END cmd=$cmd")
                finish(isCompleted = true)
                return
            }
            if (cmd == Constants.MSG_RUDP_PLAYER_JOIN) {
                val a = CryptoProto.svFrame(104, nrMask, 0, 2, null, 1, byteArrayOf(1, 0), udpKeyBytes)
                runCatching { sendBytes(a) }
                return
            }
            val (typ, reply) = CryptoProto.replyFor(frame, udpKeyBytes, matchCode)
            when (typ) {
                "HELLO" -> if (ackState == "waiting_for_hello_reply") {
                    reply?.let { runCatching { sendBytes(it) } }
                    ackState = "ack_sent_waiting"
                }
                "ACK" -> {
                    when (ackState) {
                        "waiting_for_hello_reply" -> {
                            reply?.let { runCatching { sendBytes(it) } }
                            ackState = "ready_to_send_thunder"
                            readyToSendSignal.complete(Unit)
                        }
                        "ack_sent_waiting" -> {
                            ackState = "ready_to_send_thunder"
                            readyToSendSignal.complete(Unit)
                        }
                        else -> reply?.let { runCatching { sendBytes(it) } }
                    }
                }
                "PING" -> reply?.let { runCatching { sendBytes(it) } }
                "JOIN_MATCH" -> if (!joinMatchRcv) {
                    reply?.let { runCatching { sendBytes(it) } }
                    joinMatchRcv = true
                }
            }
        }
    }

    private fun ensureReactorStarted() {
        if (!reactorStarted.compareAndSet(false, true)) return
        val selector = reactorSelector
        Thread({
            runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_FOREGROUND) }
            val recvBuf = ByteBuffer.allocateDirect(65535)
            while (true) {
                try {
                    drainCloses()
                    drainRegistrations(selector)
                    selector.select(50L)
                    val iter = selector.selectedKeys().iterator()
                    while (iter.hasNext()) {
                        val key = iter.next()
                        iter.remove()
                        if (!key.isValid) continue
                        val session = key.attachment() as? UdpSession ?: continue
                        if (session.stopped.get() || !session.channel.isOpen) {
                            closeSessionNow(session)
                            continue
                        }
                        if (key.isReadable) {
                            drainSessionReads(session, recvBuf)
                        }
                    }
                } catch (_: Throwable) {
                }
            }
        }, "rcglory-udp-reactor").apply {
            isDaemon = true
            priority = (Thread.NORM_PRIORITY + 2).coerceAtMost(Thread.MAX_PRIORITY)
            start()
        }
    }

    private fun drainCloses() {
        while (true) {
            val s = pendingCloses.poll() ?: break
            closeSessionNow(s)
        }
    }

    private fun closeSessionNow(session: UdpSession) {
        try {
            session.selectionKey?.cancel()
            session.selectionKey = null
        } catch (_: Exception) {
        }
        try {
            session.channel.close()
        } catch (_: Exception) {
        }
    }

    private fun drainRegistrations(selector: Selector) {
        while (true) {
            val s = pendingRegistrations.poll() ?: break
            if (s.stopped.get() || !s.channel.isOpen) {
                closeSessionNow(s)
                continue
            }
            try {
                s.selectionKey = s.channel.register(selector, SelectionKey.OP_READ, s)
            } catch (_: Exception) {
                s.finish(isCompleted = false)
                closeSessionNow(s)
            }
        }
    }

    private fun drainSessionReads(session: UdpSession, recvBuf: ByteBuffer) {
        for (pktIdx in 0 until 64) {
            if (session.stopped.get() || !session.channel.isOpen) break
            recvBuf.clear()
            val sender = try {
                session.channel.receive(recvBuf)
            } catch (_: PortUnreachableException) {
                handleReadReset(session)
                break
            } catch (_: IOException) {
                handleReadReset(session)
                break
            } catch (_: Exception) {
                break
            } ?: break
            if (sender is InetSocketAddress) {
                session.lastSenderAddr = sender
            }
            recvBuf.flip()
            val n = recvBuf.remaining()
            if (n <= 0) continue
            val data = ByteArray(n)
            recvBuf.get(data)
            try {
                session.onDatagram(data)
            } catch (_: Throwable) {
            }
        }
    }

    private fun handleReadReset(session: UdpSession) {
        val resets = session.consecutiveResets.incrementAndGet()
        val elapsedSec = (System.currentTimeMillis() - session.startMs) / 1000.0
        if (session.ackState == "thunder_sharma_sent" && resets >= 3 && elapsedSec >= 10.0) {
            session.closeReason = "UDP closed ${elapsedSec.toInt()}s"
            session.onLog("success", "[MATCH #${session.matchIndex}] Finished naturally (${session.closeReason})")
            session.finish(isCompleted = true)
            closeSessionNow(session)
        } else if (resets >= 6 && elapsedSec >= 20.0) {
            session.closeReason = "UDP reset ($resets resets)"
            session.finish(isCompleted = false)
            closeSessionNow(session)
        }
    }

    private fun adaptiveMoveIntervalMs(): Long {
        val n = liveUdpGames.get()
        return if (n <= 18) Constants.AUTO_MOVE_TICK_INTERVAL_MS
        else minOf(340L, Constants.AUTO_MOVE_TICK_INTERVAL_MS + (n - 18) * 4L)
    }

    suspend fun playGame(
        serverIpPort: String,
        thunderHex: String,
        sharmaHex: String,
        udpKeyHex: String,
        matchCode: String,
        accountId: Long,
        matchIndex: Int,
        isPaused: () -> Boolean,
        onLog: (String, String) -> Unit,
        onMatchStarted: suspend () -> Unit = {},
        onMatchCompleted: suspend () -> Unit
    ) {
        ensureReactorStarted()
        liveUdpGames.incrementAndGet()
        val startMs = System.currentTimeMillis()
        var session: UdpSession? = null
        val moveState = MoveState()

        try {
            val parts = serverIpPort.split(":")
            val rawIp = parts.getOrNull(0)?.trim().orEmpty()
            val port = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 10001
            if (rawIp.isBlank()) return
            val (resolvedIp, remoteAddr) = withContext(Dispatchers.IO) {
                val rip = networkOptimizer.resolveHostCloudflare(rawIp)
                rip to InetAddress.getByName(rip)
            }
            val udpKeyBytes = with(CryptoProto) { udpKeyHex.hexToBytes() }
            val (_, nrMask) = CryptoProto.layoutsFromMask(matchCode)
            val thunderBytes = with(CryptoProto) { thunderHex.hexToBytes() }
            val sharmaBytes = with(CryptoProto) { sharmaHex.hexToBytes() }

            val targetAddr = InetSocketAddress(remoteAddr, port)
            val channel = DatagramChannel.open().apply {
                configureBlocking(false)
                try {
                    socket().bind(InetSocketAddress(0))
                    networkOptimizer.configureUdpSocket(socket())
                } catch (_: Exception) {
                }
            }

            val s = UdpSession(
                channel = channel,
                targetAddr = targetAddr,
                udpKeyBytes = udpKeyBytes,
                matchCode = matchCode,
                nrMask = nrMask,
                matchIndex = matchIndex,
                startMs = startMs,
                moveState = moveState,
                onLog = onLog
            )
            session = s
            pendingRegistrations.add(s)
            reactorSelector.wakeup()

            val pingKeys = intArrayOf(102, 109, 105, 108, 107, 110, 111, 112)
            var pingIdx = 0
            var lastPingMs = 0L
            var nextPingDelay = Random.nextLong(2600L, 3400L)

            fun maybeSendUdpPing(now: Long) {
                if (now - lastPingMs < nextPingDelay) return
                lastPingMs = now
                nextPingDelay = Random.nextLong(2600L, 3400L)
                runCatching {
                    val pk = pingKeys[pingIdx++ % pingKeys.size]
                    val counter = ((now - procStartMs) + 120_000L) and 0xFFFFFFFFL
                    val cBytes = ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN)
                        .putInt(counter.toInt())
                        .putShort(0)
                        .array()
                    moveState.pingSent[counter] = now
                    val pingPkt = CryptoProto.svFrame(
                        pk, nrMask, 0, Constants.MSG_UDP_PING, null, 0, cBytes, udpKeyBytes, encrypted = false
                    )
                    s.sendBytes(pingPkt)
                }
            }

            val helloDelay = Random.nextLong(5L, 20L)
            delay(helloDelay)
            val helloTag = "${accountId}_${Random.nextInt(1000, 9999)}"
            val helloBytes = with(CryptoProto) {
                buildHelloPacket(helloTag, udpKeyBytes, matchCode).hexToBytes()
            }
            s.sendBytes(helloBytes)
            s.lastActivityMs.set(System.currentTimeMillis())
            maybeSendUdpPing(System.currentTimeMillis())
            onLog("info", "[MATCH #$matchIndex] UDP Handshake -> $serverIpPort")

            // Event-driven wait for HELLO -> ACK handshake (immediate wake on arrival)
            var lastHelloRetryMs = System.currentTimeMillis()
            while (coroutineContextActive() && !s.stopped.get() && s.ackState != "ready_to_send_thunder") {
                val now = System.currentTimeMillis()
                val elapsedSec = (now - startMs) / 1000.0
                if (elapsedSec > 25.0) {
                    s.closeReason = "Handshake timeout"
                    onLog("warn", "[MATCH #$matchIndex] Handshake timeout")
                    s.finish(isCompleted = false)
                    break
                }
                if (isPaused()) {
                    s.closeReason = "Paused"
                    s.finish(isCompleted = false)
                    break
                }
                maybeSendUdpPing(now)
                if (now - lastHelloRetryMs > 1_200L && s.ackState == "waiting_for_hello_reply") {
                    s.sendBytes(helloBytes)
                    lastHelloRetryMs = now
                }
                withTimeoutOrNull(180L) {
                    s.readyToSendSignal.await()
                }
            }

            if (!s.stopped.get() && s.ackState == "ready_to_send_thunder") {
                s.sendBytes(thunderBytes)
                delay(10L)
                val ackPkt = CryptoProto.svFrame(104, nrMask, 0, 2, null, 1, byteArrayOf(1, 0), udpKeyBytes)
                s.sendBytes(ackPkt)
                delay(15L)
                s.sendBytes(sharmaBytes)
                s.ackState = "thunder_sharma_sent"
                s.lastActivityMs.set(System.currentTimeMillis())
                onLog("success", "[MATCH #$matchIndex] Startup delivered")
                runCatching { onMatchStarted() }

                // Unified lightweight match simulation + anti-AFK + watchdog loop (1 coroutine per match)
                var lastTickMs = 0L
                var nextTickDelay = Random.nextLong(1600L, 2100L)
                var tickVal = 60L
                var prevPhysx: Int? = null

                var pos: DoubleArray? = null
                var seenSeq = 0
                var heading = Random.nextDouble(-PI, PI)
                var anchor: DoubleArray? = null
                var target: DoubleArray? = null
                var targetSetAtMs = 0L
                var lastMoveMs = System.currentTimeMillis()

                while (coroutineContextActive() && !s.stopped.get()) {
                    val now = System.currentTimeMillis()
                    val elapsedSec = (now - startMs) / 1000.0
                    if (elapsedSec > Constants.MAX_MATCH_DURATION_SEC) {
                        s.closeReason = "Max duration"
                        s.finish(isCompleted = false)
                        break
                    }
                    if (isPaused()) {
                        s.closeReason = "Paused"
                        s.finish(isCompleted = false)
                        break
                    }
                    val idleSec = (now - s.lastActivityMs.get()) / 1000.0
                    if (idleSec > Constants.MATCH_IDLE_TIMEOUT_SEC) {
                        onLog("success", "[MATCH #$matchIndex] Finished naturally (UDP idle)")
                        s.finish(isCompleted = true)
                        break
                    }

                    // 1. Periodic UDP ping
                    maybeSendUdpPing(now)

                    // 2. Periodic phase tick 2000
                    if (moveState.slot != null && now - lastTickMs >= nextTickDelay) {
                        lastTickMs = now
                        nextTickDelay = Random.nextLong(1600L, 2100L)
                        runCatching {
                            val curPx = moveState.serverPhysxState
                            if (prevPhysx != null && prevPhysx != curPx && (curPx == 3 || curPx == 4)) {
                                tickVal = 60L
                            }
                            prevPhysx = curPx
                            tickVal += 60L
                            val ackOrd = moveState.pendingAck.also { moveState.pendingAck = null }
                            val msgKey = Constants.AUTO_MOVE_MSG_KEYS.random()
                            val tickPkt = CryptoProto.buildPhaseTick2000(udpKeyBytes, matchCode, msgKey, tickVal, ackOrd)
                            s.sendBytes(tickPkt)
                        }
                    }

                    // 3. Anti-AFK movement 2001 once spawned
                    val sp = moveState.serverPos
                    if (moveState.slot != null && sp != null) {
                        if (pos == null) {
                            pos = sp.copyOf()
                            anchor = sp.copyOf()
                            seenSeq = moveState.serverUpdateSeq
                        }
                        val dtMs = maxOf(10.0, (now - lastMoveMs).toDouble())
                        lastMoveMs = now
                        val curPos = pos!!
                        if (moveState.serverUpdateSeq != seenSeq) {
                            seenSeq = moveState.serverUpdateSeq
                            val px = moveState.serverPhysxState ?: 0
                            if (px != 0 || hypot(sp[0] - curPos[0], sp[2] - curPos[2]) > 800.0 || abs(sp[1] - curPos[1]) > 300.0) {
                                curPos[0] = sp[0]; curPos[1] = sp[1]; curPos[2] = sp[2]
                                if (px == 0) anchor = sp.copyOf()
                            }
                        }

                        val pxState = moveState.serverPhysxState ?: 0
                        var ux = sin(heading)
                        var uz = cos(heading)
                        var stick = doubleArrayOf((ux * 100).roundToInt().toDouble(), 0.0, (uz * 100).roundToInt().toDouble())
                        val moveInput: DoubleArray
                        val vel: DoubleArray
                        val pose: Int

                        if (pxState != 0) {
                            moveInput = if (pxState == 2 || pxState == 4) doubleArrayOf(-71.0, 71.0) else doubleArrayOf(0.0, 0.0)
                            vel = doubleArrayOf(0.0, moveState.serverVelY.toDouble(), 0.0)
                            pose = if (pxState == 4) 5 else 0
                            heading += Random.nextDouble(-0.08, 0.08)
                        } else {
                            val anc = anchor ?: curPos
                            if (target == null || now - targetSetAtMs > 8000L) {
                                val ang = Random.nextDouble(-PI, PI)
                                val dist = Random.nextDouble(400.0, Constants.AUTO_MOVE_RADIUS)
                                target = doubleArrayOf(
                                    anc[0] + sin(ang) * dist,
                                    curPos[1],
                                    anc[2] + cos(ang) * dist
                                )
                                targetSetAtMs = now
                            }
                            val tgt = target!!
                            val dx = tgt[0] - curPos[0]
                            val dz = tgt[2] - curPos[2]
                            if (hypot(dx, dz) < 120.0) {
                                target = null
                                moveInput = doubleArrayOf(0.0, 0.0)
                                vel = doubleArrayOf(0.0, 0.0, 0.0)
                                pose = 0
                            } else {
                                val want = atan2(dx, dz)
                                var diff = (want - heading + PI) % (2.0 * PI) - PI
                                if (diff < -PI) diff += 2.0 * PI
                                val maxTurn = Math.toRadians(Constants.AUTO_MOVE_TURN_PER_TICK)
                                heading += diff.coerceIn(-maxTurn, maxTurn)
                                ux = sin(heading)
                                uz = cos(heading)
                                stick = doubleArrayOf(ux * 100.0, 0.0, uz * 100.0)
                                moveInput = doubleArrayOf(stick[0], stick[2])
                                val speed = Constants.AUTO_MOVE_RUN_SPEED * Random.nextDouble(0.85, 1.05)
                                val step = speed * dtMs / 100.0
                                vel = doubleArrayOf(ux * speed, 0.0, uz * speed)
                                pose = 2
                                curPos[0] += ux * step
                                curPos[2] += uz * step
                            }
                        }

                        runCatching {
                            val facing = doubleArrayOf(sin(heading), 0.0, cos(heading))
                            val rtt = (moveState.rttMs ?: Constants.AUTO_MOVE_DEFAULT_RTT).coerceIn(10, 1000)
                            val ack = moveState.pendingAck.also { moveState.pendingAck = null }
                            val movePkt = CryptoProto.buildPlayerStateSync2001(
                                keyBytes = udpKeyBytes,
                                mask = matchCode,
                                msgKey = Constants.AUTO_MOVE_MSG_KEYS.random(),
                                slot = moveState.slot ?: 0,
                                pos = curPos,
                                stick = stick,
                                moveInput = moveInput,
                                vel = vel,
                                physxState = pxState,
                                physxPose = pose,
                                facing = facing,
                                netTick = rtt,
                                counterMs = (now - moveState.sessionStartMs).coerceAtLeast(0L),
                                ackOrder = ack
                            )
                            s.sendBytes(movePkt)
                        }
                    }

                    withTimeoutOrNull(adaptiveMoveIntervalMs()) {
                        s.matchEndSignal.await()
                    }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            if (session != null && !session.completed) {
                onLog("warn", "[MATCH #$matchIndex] Cancelled before completion")
            }
            throw e
        } catch (t: Throwable) {
            session?.closeReason = t.message ?: "UDP error"
            onLog("error", "[MATCH #$matchIndex] ${t.message ?: "UDP error"}")
        } finally {
            liveUdpGames.decrementAndGet().coerceAtLeast(0)
            val completed = session?.completed == true
            val reason = session?.closeReason?.ifBlank { "Closed" } ?: "Closed"
            session?.let {
                it.stopped.set(true)
                pendingCloses.add(it)
                reactorSelector.wakeup()
            }
            if (completed) {
                withContext(NonCancellable) {
                    runCatching { onMatchCompleted() }
                }
            } else if (session?.ackState == "thunder_sharma_sent") {
                onLog("warn", "[MATCH #$matchIndex] Closed incomplete ($reason)")
            }
        }
    }

    suspend fun playGameInd(
        serverIpPort: String,
        udpKeyHex: String,
        matchCode: String,
        accountId: Long,
        matchId: Long,
        gameMode: Int,
        mapId: Int,
        jwtToken: String,
        region: String,
        gameVersion: String,
        strongholdRaw: String,
        matchIndex: Int,
        isPaused: () -> Boolean,
        onLog: (String, String) -> Unit,
        onMatchStarted: suspend () -> Unit = {},
        onMatchCompleted: suspend () -> Unit
    ) {
        liveUdpGames.incrementAndGet()
        var sock: DatagramSocket? = null
        var completed = false
        var started = false
        val mainLoopStartMs: Long

        try {
            val parts = serverIpPort.split(":")
            val rawIp = parts.getOrNull(0)?.trim().orEmpty()
            val port = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 10001
            if (rawIp.isBlank() || jwtToken.isBlank()) return

            val udpKey = with(CryptoProto) { udpKeyHex.hexToBytes() }
            val order = CryptoProto.parseIndOrderMask(matchCode)
            val (part1, part2) = CryptoProto.splitIndJwtToken(jwtToken)

            val resolvedIp = withContext(Dispatchers.IO) {
                networkOptimizer.resolveHostCloudflare(rawIp)
            }

            val ds = withContext(Dispatchers.IO) {
                val remoteAddr = InetAddress.getByName(resolvedIp)
                DatagramSocket().apply {
                    receiveBufferSize = 1 shl 20
                    networkOptimizer.configureUdpSocket(this)
                    connect(remoteAddr, port)
                }
            }
            sock = ds

            fun sendRaw(pkt: ByteArray) {
                if (ds.isClosed) return
                ds.send(DatagramPacket(pkt, pkt.size))
                networkOptimizer.recordPacketSent()
            }

            val hello = CryptoProto.buildIndHelloPacket(accountId, "3186", udpKey, order)
            withContext(Dispatchers.IO) { sendRaw(hello) }
            onLog("info", "[IND MATCH #$matchIndex] UDP Handshake -> $serverIpPort")

            var gotServerHello = false
            var gotServerAck = false
            val helloDeadlineMs = System.currentTimeMillis() + 15_000L
            var lastHelloSendMs = System.currentTimeMillis()
            val ackedHelloOids = HashSet<Int>()
            val recvBuf = ByteArray(65535)
            val recvPkt = DatagramPacket(recvBuf, recvBuf.size)

            withContext(Dispatchers.IO) {
                ds.soTimeout = 500
                while (coroutineContextActive() && !isPaused() &&
                    System.currentTimeMillis() < helloDeadlineMs &&
                    !(gotServerHello && gotServerAck)
                ) {
                    val data = try {
                        ds.receive(recvPkt)
                        networkOptimizer.recordPacketReceived()
                        recvPkt.data.copyOfRange(0, recvPkt.length)
                    } catch (_: SocketTimeoutException) {
                        val now = System.currentTimeMillis()
                        if (now - lastHelloSendMs >= 1_000L) {
                            runCatching { sendRaw(hello) }
                            lastHelloSendMs = now
                        }
                        null
                    } catch (_: Exception) {
                        break
                    } ?: continue

                    val dec = CryptoProto.decodeIndUdp(data, udpKey, order) ?: continue
                    if (dec.cmd == 1 && !gotServerHello) {
                        gotServerHello = true
                        if (ackedHelloOids.add(dec.orderId)) {
                            val ackPkt = CryptoProto.encodeIndUdp(
                                cmd = 2, so = 0, oid = 0, flags = 0,
                                body = byteArrayOf(1, 0), key = udpKey, order = order
                            )
                            runCatching { sendRaw(ackPkt) }
                        }
                    }
                    if (dec.cmd == 2 && !gotServerAck && !gotServerHello) {
                        gotServerAck = true
                    }
                    if (gotServerHello && !gotServerAck) {
                        gotServerAck = true
                    }
                }
            }

            if (!(gotServerHello && gotServerAck) || isPaused()) return

            val pkt447 = CryptoProto.encodeIndUdp(
                cmd = 447, so = 2, oid = 0, flags = 1,
                body = CryptoProto.buildIndJoinPrepareBody(part1),
                key = udpKey, order = order
            )
            withContext(Dispatchers.IO) { sendRaw(pkt447) }

            var gotAck447 = false
            val deadline447Ms = System.currentTimeMillis() + 10_000L
            var last447Ms = System.currentTimeMillis()
            val ackedOids447 = HashSet<Int>()

            withContext(Dispatchers.IO) {
                ds.soTimeout = 300
                while (coroutineContextActive() && !isPaused() &&
                    System.currentTimeMillis() < deadline447Ms && !gotAck447
                ) {
                    val data = try {
                        ds.receive(recvPkt)
                        networkOptimizer.recordPacketReceived()
                        recvPkt.data.copyOfRange(0, recvPkt.length)
                    } catch (_: SocketTimeoutException) {
                        val now = System.currentTimeMillis()
                        if (now - last447Ms >= 1_000L) {
                            runCatching { sendRaw(pkt447) }
                            last447Ms = now
                        }
                        null
                    } catch (_: Exception) {
                        break
                    } ?: continue

                    val dec = CryptoProto.decodeIndUdp(data, udpKey, order) ?: continue
                    if (dec.cmd == 2) {
                        gotAck447 = true
                        break
                    }
                    if (dec.reliable && ackedOids447.add(dec.orderId)) {
                        val req = (dec.orderId + 1) and 0xFFFF
                        val le16 = byteArrayOf((req and 0xFF).toByte(), ((req ushr 8) and 0xFF).toByte())
                        val ackPkt = CryptoProto.encodeIndUdp(
                            cmd = 2, so = 0, oid = 0, flags = 0,
                            body = le16, key = udpKey, order = order
                        )
                        runCatching { sendRaw(ackPkt) }
                    }
                }
            }

            if (!gotAck447 || isPaused()) return

            val strongholdStr = strongholdRaw.ifBlank {
                "csoversea.stronghold.freefiremobile.com;0.0.0.0;34.126.76.45;34.87.177.14;34.87.170.230;35.185.183.57"
            }
            val body448 = CryptoProto.buildInd448Body(
                accountId = accountId,
                matchId = matchId,
                gameMode = gameMode,
                mapId = mapId,
                country = region,
                clientVersion = gameVersion,
                clientVersionCode = "2019121229",
                clientUrl = strongholdStr,
                sessionTag = System.currentTimeMillis() * 1000L,
                clientIp = rawIp,
                clientFingerprint = "d21389b1e7a092f0d6516dbc3733e7e74467eacf82869f1d7ca440f94d594201",
                tokenPart2 = part2
            )
            val pkt448 = CryptoProto.encodeIndUdp(
                cmd = 448, so = 2, oid = 1, flags = 1,
                body = body448, key = udpKey, order = order
            )
            withContext(Dispatchers.IO) { sendRaw(pkt448) }
            started = true
            onLog("success", "[IND MATCH #$matchIndex] Match packet delivered (ID: $matchId)")
            runCatching { onMatchStarted() }

            mainLoopStartMs = System.currentTimeMillis()
            var lastRecvMs = mainLoopStartMs
            var lastPingMs = mainLoopStartMs
            val mainAckedOids = HashSet<Int>()
            val noDataTimeoutMs = 30_000L

            withContext(Dispatchers.IO) {
                ds.soTimeout = 1000
                while (coroutineContextActive() && !isPaused()) {
                    val now = System.currentTimeMillis()
                    if (now - mainLoopStartMs > Constants.MAX_MATCH_DURATION_SEC * 1000L) {
                        break
                    }
                    if (now - lastPingMs >= 4_000L) {
                        lastPingMs = now
                        val pingPkt = CryptoProto.encodeIndUdp(
                            cmd = 3, so = 0, oid = 0, flags = 0,
                            body = CryptoProto.buildIndPingBody(),
                            key = udpKey, order = order
                        )
                        runCatching { sendRaw(pingPkt) }
                    }

                    val data = try {
                        ds.receive(recvPkt)
                        networkOptimizer.recordPacketReceived()
                        recvPkt.data.copyOfRange(0, recvPkt.length)
                    } catch (_: SocketTimeoutException) {
                        val tNow = System.currentTimeMillis()
                        if (tNow - lastRecvMs > noDataTimeoutMs) {
                            completed = (tNow - mainLoopStartMs) >= 10_000L
                            onLog("success", "[IND MATCH #$matchIndex] Finished naturally (idle 30s)")
                            break
                        }
                        null
                    } catch (_: Exception) {
                        completed = (System.currentTimeMillis() - mainLoopStartMs) >= 10_000L
                        break
                    } ?: continue

                    lastRecvMs = System.currentTimeMillis()
                    val dec = CryptoProto.decodeIndUdp(data, udpKey, order) ?: continue
                    if (dec.reliable && mainAckedOids.add(dec.orderId)) {
                        val req = (dec.orderId + 1) and 0xFFFF
                        val le16 = byteArrayOf((req and 0xFF).toByte(), ((req ushr 8) and 0xFF).toByte())
                        val ackPkt = CryptoProto.encodeIndUdp(
                            cmd = 2, so = 0, oid = 0, flags = 0,
                            body = le16, key = udpKey, order = order
                        )
                        runCatching { sendRaw(ackPkt) }
                    }

                    if (dec.cmd == 103) {
                        completed = true
                        onLog("success", "[IND MATCH #$matchIndex] END cmd=103")
                        break
                    }

                    if (dec.cmd == 2000 && dec.body.isNotEmpty()) {
                        CryptoProto.decodeIndServerTime(dec.body)?.let { (tick, _) ->
                            val syncAck = CryptoProto.encodeIndUdp(
                                cmd = 2000, so = 0, oid = 0, flags = 1,
                                body = CryptoProto.buildIndSyncTimeAck(tick),
                                key = udpKey, order = order
                            )
                            runCatching { sendRaw(syncAck) }
                        }
                    }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (t: Throwable) {
            onLog("error", "[IND MATCH #$matchIndex] ${t.message ?: "UDP error"}")
        } finally {
            liveUdpGames.decrementAndGet().coerceAtLeast(0)
            runCatching { sock?.close() }
            if (completed) {
                withContext(NonCancellable) {
                    runCatching { onMatchCompleted() }
                }
            } else if (started) {
                onLog("warn", "[IND MATCH #$matchIndex] Closed early")
            }
        }
    }

    private suspend fun coroutineContextActive(): Boolean = kotlin.coroutines.coroutineContext.isActive
}
