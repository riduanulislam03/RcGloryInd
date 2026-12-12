package com.example.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import org.json.JSONObject
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class BoostConfig(
    val boostEnabled: Boolean = true,
    val dohEnabled: Boolean = true,
    val tcpNoDelayEnabled: Boolean = true,
    val udpLargeBufferEnabled: Boolean = true,
    val wakeAndWifiLockEnabled: Boolean = true
)

data class NetworkTelemetry(
    val networkType: String = "Checking...",
    val isConnected: Boolean = true,
    val boostActive: Boolean = true,
    val dohCacheHits: Long = 0L,
    val lastDnsMs: Long = 0L,
    val lastPingRttMs: Long = 0L,
    val packetsSent: Long = 0L,
    val packetsReceived: Long = 0L,
    val reconnectEvents: Long = 0L
)

class NetworkOptimizer(context: Context) {

    private val appContext = context.applicationContext
    private val scopeExceptionHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + scopeExceptionHandler)

    private val _config = MutableStateFlow(BoostConfig())
    val config: StateFlow<BoostConfig> = _config.asStateFlow()

    private val _telemetry = MutableStateFlow(NetworkTelemetry())
    val telemetry: StateFlow<NetworkTelemetry> = _telemetry.asStateFlow()

    private val _networkEpoch = MutableStateFlow(0L)
    val networkEpoch: StateFlow<Long> = _networkEpoch.asStateFlow()

    private data class DnsEntry(val ips: List<InetAddress>, val expiresAtMs: Long)
    private val dnsCache = ConcurrentHashMap<String, DnsEntry>()
    private val dnsCacheHits = AtomicLong(0L)
    private val pktsSent = AtomicLong(0L)
    private val pktsRecv = AtomicLong(0L)

    private var wakeLock: PowerManager.WakeLock? = null
    private var highPerfWifiLock: WifiManager.WifiLock? = null
    private var lowLatencyWifiLock: WifiManager.WifiLock? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val hasConnectedBaseline = java.util.concurrent.atomic.AtomicBoolean(false)
    private val wasDisconnected = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile private var lastTransportSig: String? = null

    private val bootstrapClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(1500, TimeUnit.MILLISECONDS)
            .readTimeout(1500, TimeUnit.MILLISECONDS)
            .writeTimeout(1500, TimeUnit.MILLISECONDS)
            .connectionPool(ConnectionPool(8, 2, TimeUnit.MINUTES))
            .build()
    }

    private val customDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            return resolveAddresses(hostname)
        }
    }

    private val systemIpv4Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val clean = hostname.trim()
            val all = InetAddress.getAllByName(clean)
                .filter { !it.isLoopbackAddress && !it.isAnyLocalAddress }
            val ipv4 = all.filterIsInstance<Inet4Address>()
            return when {
                ipv4.isNotEmpty() -> ipv4
                all.isNotEmpty() -> all
                else -> InetAddress.getAllByName(clean).toList()
            }
        }
    }

    private val sharedDispatcher: Dispatcher by lazy {
        val threadSeq = AtomicInteger(0)
        val factory = ThreadFactory { r ->
            Thread({
                runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_FOREGROUND) }
                r.run()
            }, "rcglory-http-${threadSeq.incrementAndGet()}").apply {
                isDaemon = true
                priority = (Thread.NORM_PRIORITY + 2).coerceAtMost(Thread.MAX_PRIORITY)
            }
        }
        val exec = ThreadPoolExecutor(
            8,
            Int.MAX_VALUE,
            60L,
            TimeUnit.SECONDS,
            SynchronousQueue(),
            factory
        )
        Dispatcher(exec).apply {
            maxRequests = 256
            maxRequestsPerHost = 64
        }
    }

    val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dispatcher(sharedDispatcher)
            .dns(customDns)
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .connectionPool(ConnectionPool(64, 5, TimeUnit.MINUTES))
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(14, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    val fastHttpClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(7, TimeUnit.SECONDS)
            .writeTimeout(7, TimeUnit.SECONDS)
            .build()
    }

    val http1Client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dispatcher(sharedDispatcher)
            .dns(customDns)
            .protocols(listOf(Protocol.HTTP_1_1))
            .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(14, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    val http1SystemClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dispatcher(sharedDispatcher)
            .dns(systemIpv4Dns)
            .protocols(listOf(Protocol.HTTP_1_1))
            .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun evictAllConnections() {
        runCatching { httpClient.connectionPool.evictAll() }
        runCatching { fastHttpClient.connectionPool.evictAll() }
        runCatching { http1Client.connectionPool.evictAll() }
        runCatching { http1SystemClient.connectionPool.evictAll() }
    }

    init {
        registerConnectivityMonitor()
        refreshNetworkState()
        prewarmDns()
    }

    private fun prewarmDns() {
        scope.launch {
            listOf(
                Constants.LOGIN_HOST,
                "version.ggwhitehawk.com",
                "100067.connect.garena.com",
                "clientbp.ppmainecoonghj.com",
                "clientbp.freefireind.in"
            ).forEach { h ->
                runCatching { resolveAddresses(h) }
            }
        }
    }

    fun isIgnoringBatteryOptimizations(): Boolean {
        return try {
            val pm = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.isIgnoringBatteryOptimizations(appContext.packageName)
        } catch (_: Exception) {
            true
        }
    }

    fun updateConfig(transform: (BoostConfig) -> BoostConfig) {
        _config.update(transform)
        _telemetry.update { it.copy(boostActive = _config.value.boostEnabled) }
        if (!_config.value.boostEnabled || !_config.value.wakeAndWifiLockEnabled) {
            releaseLocks()
        } else {
            acquireLocks()
        }
    }

    @Synchronized
    fun acquireLocks() {
        val cfg = _config.value
        if (!cfg.boostEnabled || !cfg.wakeAndWifiLockEnabled) return
        try {
            if (wakeLock == null) {
                val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RCGloryPro::LocalHostWakeLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            // Refresh 10-hour deadline unconditionally (setReferenceCounted(false) safely extends lease)
            wakeLock?.acquire(10 * 60 * 60 * 1000L)
        } catch (_: Exception) {
        }
        val wm = runCatching { appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager }.getOrNull()
        // WIFI_MODE_FULL_HIGH_PERF stays active in background & screen-off (unlike LOW_LATENCY alone on Q+)
        try {
            if (highPerfWifiLock == null && wm != null) {
                @Suppress("DEPRECATION")
                highPerfWifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "RCGloryPro::HighPerfWifiLock").apply {
                    setReferenceCounted(false)
                }
            }
            if (highPerfWifiLock?.isHeld == false) {
                highPerfWifiLock?.acquire()
            }
        } catch (_: Exception) {
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                if (lowLatencyWifiLock == null && wm != null) {
                    lowLatencyWifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "RCGloryPro::LowLatencyWifiLock").apply {
                        setReferenceCounted(false)
                    }
                }
                if (lowLatencyWifiLock?.isHeld == false) {
                    lowLatencyWifiLock?.acquire()
                }
            } catch (_: Exception) {
            }
        }
    }

    @Synchronized
    fun releaseLocks() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {
        }
        try {
            if (highPerfWifiLock?.isHeld == true) highPerfWifiLock?.release()
        } catch (_: Exception) {
        }
        try {
            if (lowLatencyWifiLock?.isHeld == true) lowLatencyWifiLock?.release()
        } catch (_: Exception) {
        }
    }

    private fun isVpnActive(caps: NetworkCapabilities?): Boolean =
        caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true

    fun configureTcpSocket(sock: Socket) {
        val cfg = _config.value
        try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            cm?.activeNetwork?.let { net ->
                val caps = cm.getNetworkCapabilities(net)
                if (!isVpnActive(caps)) {
                    runCatching { net.bindSocket(sock) }
                }
            }
            sock.keepAlive = true
            if (cfg.boostEnabled && cfg.tcpNoDelayEnabled) {
                sock.tcpNoDelay = true
                sock.receiveBufferSize = 131072
                sock.sendBufferSize = 131072
                sock.trafficClass = 0x10 // IPTOS_LOWDELAY
            }
        } catch (_: Exception) {
        }
    }

    fun configureUdpSocket(sock: DatagramSocket) {
        val cfg = _config.value
        try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            cm?.activeNetwork?.let { net ->
                val caps = cm.getNetworkCapabilities(net)
                if (!isVpnActive(caps)) {
                    runCatching { net.bindSocket(sock) }
                }
            }
            if (cfg.boostEnabled && cfg.udpLargeBufferEnabled) {
                sock.receiveBufferSize = 524288
                sock.sendBufferSize = 524288
                sock.trafficClass = 0x10
            }
        } catch (_: Exception) {
        }
    }

    fun recordPacketSent() {
        val count = pktsSent.incrementAndGet()
        if (count % 20L == 0L || count < 10L) {
            _telemetry.update { it.copy(packetsSent = count) }
        }
    }

    fun recordPacketReceived() {
        val count = pktsRecv.incrementAndGet()
        if (count % 20L == 0L || count < 10L) {
            _telemetry.update { it.copy(packetsReceived = count) }
        }
    }

    fun recordPingRtt(rttMs: Long) {
        _telemetry.update { it.copy(lastPingRttMs = rttMs.coerceAtLeast(1L)) }
    }

    fun recordReconnect() {
        _telemetry.update { it.copy(reconnectEvents = it.reconnectEvents + 1) }
    }

    fun resolveHostCloudflare(host: String): String {
        val clean = host.trim()
        if (clean.isEmpty()) return "202.81.106.94"
        if (clean.split('.').let { p -> p.size == 4 && p.all { it.toIntOrNull() in 0..255 } }) {
            return clean
        }
        return resolveAddresses(clean).firstOrNull()?.hostAddress ?: clean
    }

    fun resolveAddresses(host: String): List<InetAddress> {
        val clean = host.trim()
        val now = SystemClock.elapsedRealtime()
        val cached = dnsCache[clean]
        if (cached != null && now < cached.expiresAtMs && cached.ips.isNotEmpty()) {
            val hits = dnsCacheHits.incrementAndGet()
            _telemetry.update { it.copy(dohCacheHits = hits) }
            return cached.ips
        }

        val start = SystemClock.elapsedRealtime()
        val cfg = _config.value

        // 1. System IPv4 DNS first (sub-50ms on normal networks, avoids IPv6 stalls)
        val systemAddrs: List<InetAddress> = try {
            InetAddress.getAllByName(clean)
                .filter { !it.isLoopbackAddress && !it.isAnyLocalAddress }
        } catch (_: Exception) {
            emptyList()
        }
        val ipv4Only = systemAddrs.filterIsInstance<Inet4Address>()
        var resolved: List<InetAddress> = if (ipv4Only.isNotEmpty()) ipv4Only else systemAddrs

        // 2. Fallback to Cloudflare / Google DoH if system DNS failed or had no IPv4
        if (ipv4Only.isEmpty() && cfg.boostEnabled && cfg.dohEnabled && clean != "1.1.1.1" && clean != "8.8.8.8") {
            val dohResolved = queryDoh("https://1.1.1.1/dns-query?name=$clean&type=A", "cloudflare-dns.com")
                ?: queryDoh("https://8.8.8.8/resolve?name=$clean&type=A", null)
            if (!dohResolved.isNullOrEmpty()) {
                resolved = dohResolved
            }
        }

        if (resolved.isNotEmpty()) {
            val elapsed = (SystemClock.elapsedRealtime() - start).coerceAtLeast(1L)
            dnsCache[clean] = DnsEntry(resolved, now + 300_000L)
            _telemetry.update { it.copy(lastDnsMs = elapsed) }
            return resolved
        }

        return InetAddress.getAllByName(clean).toList()
    }

    private fun queryDoh(url: String, hostHeader: String?): List<InetAddress>? {
        return try {
            val reqB = Request.Builder()
                .url(url)
                .header("Accept", "application/dns-json")
            if (hostHeader != null) reqB.header("Host", hostHeader)
            bootstrapClient.newCall(reqB.build()).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                val json = JSONObject(body)
                val arr = json.optJSONArray("Answer") ?: return null
                val out = ArrayList<InetAddress>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    if (obj.optInt("type") == 1) {
                        val ip = obj.optString("data").trim()
                        if (ip.isNotEmpty()) {
                            out.add(InetAddress.getByName(ip))
                        }
                    }
                }
                if (out.isNotEmpty()) out else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun transportSignature(caps: NetworkCapabilities?): String {
        if (caps == null) return "NONE"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "CELL"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETH"
            else -> "OTHER"
        }
    }

    private fun registerConnectivityMonitor() {
        try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val caps = cm.getNetworkCapabilities(network)
                    if (isVpnActive(caps)) {
                        // VPN wrapper attaches/detaches over existing transport: do not restart squads
                        dnsCache.clear()
                        refreshNetworkState()
                        return
                    }
                    val sig = transportSignature(caps)
                    val prevSig = lastTransportSig
                    lastTransportSig = sig

                    val isInitial = !hasConnectedBaseline.getAndSet(true)
                    val recovered = wasDisconnected.getAndSet(false)
                    val switched = !isInitial && prevSig != null && prevSig != "NONE" && sig != "NONE" && prevSig != sig

                    if (recovered || switched) {
                        dnsCache.clear()
                        evictAllConnections()
                        _networkEpoch.value = _networkEpoch.value + 1L
                        prewarmDns()
                    }
                    refreshNetworkState()
                }

                override fun onLost(network: Network) {
                    val capsLost = runCatching { cm.getNetworkCapabilities(network) }.getOrNull()
                    if (isVpnActive(capsLost)) {
                        dnsCache.clear()
                        refreshNetworkState()
                        return
                    }
                    val active = cm.activeNetwork
                    val caps = cm.getNetworkCapabilities(active)
                    val stillOnline = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                    if (!stillOnline) {
                        wasDisconnected.set(true)
                        lastTransportSig = "NONE"
                        evictAllConnections()
                    }
                    refreshNetworkState()
                }

                override fun onCapabilitiesChanged(network: Network, nc: NetworkCapabilities) {
                    refreshNetworkState()
                }
            }
            networkCallback = cb
            cm.registerNetworkCallback(req, cb)
        } catch (_: Exception) {
        }
    }

    fun refreshNetworkState() {
        scope.launch {
            try {
                val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                val active = cm.activeNetwork
                val caps = cm.getNetworkCapabilities(active)
                val connected = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                val vpnOn = isVpnActive(caps)
                if (connected && !vpnOn && lastTransportSig == null) {
                    lastTransportSig = transportSignature(caps)
                    hasConnectedBaseline.set(true)
                }
                val baseType = when {
                    caps == null -> "Offline"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi Low-Latency"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "4G / 5G Turbo"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                    vpnOn -> "VPN Protected"
                    else -> if (connected) "Connected" else "Offline"
                }
                val type = if (vpnOn && !baseType.contains("VPN")) "$baseType · VPN" else baseType
                _telemetry.update { it.copy(networkType = type, isConnected = connected) }
            } catch (_: Exception) {
            }
        }
    }

    fun destroy() {
        releaseLocks()
        try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            networkCallback?.let { cm.unregisterNetworkCallback(it) }
        } catch (_: Exception) {
        }
    }
}
