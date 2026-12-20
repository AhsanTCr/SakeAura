package com.example.shield

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import com.example.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.Locale

enum class StrictDnsProvider(
    val displayName: String,
    val privateDnsHost: String,
    val ipv4Primary: String,
    val description: String
) {
    CLEANBROWSING_ADULT(
        displayName = "CleanBrowsing Adult",
        privateDnsHost = "adult-filter-dns.cleanbrowsing.org",
        ipv4Primary = "185.228.168.10",
        description = "Blocks adult sites, proxies & mixed content"
    ),
    ADGUARD_FAMILY(
        displayName = "AdGuard Family",
        privateDnsHost = "family.adguard-dns.com",
        ipv4Primary = "94.140.14.15",
        description = "Blocks adult sites, ads, trackers & SafeSearch"
    ),
    CLOUDFLARE_FAMILY(
        displayName = "Cloudflare Family",
        privateDnsHost = "family.cloudflare-dns.com",
        ipv4Primary = "1.1.1.3",
        description = "Fast DNS blocking malware & adult domains"
    )
}

data class ParsedDnsQuery(
    val domain: String,
    val ipHeaderLen: Int,
    val dnsOffset: Int,
    val dnsLength: Int,
    val questionEndOffset: Int
)

data class DnsBlockedLogEntry(
    val domain: String,
    val categoryLabel: String,
    val timestampMillis: Long
)

object DnsBlockedLogBuffer {
    const val MAX_ENTRIES = 60
    private const val DEDUPE_WINDOW_MS = 3_000L

    fun prependBounded(
        existing: List<DnsBlockedLogEntry>,
        entry: DnsBlockedLogEntry,
        maxEntries: Int = MAX_ENTRIES
    ): List<DnsBlockedLogEntry> {
        val recentDup = existing.firstOrNull {
            it.domain.equals(entry.domain, ignoreCase = true) &&
                (entry.timestampMillis - it.timestampMillis) in 0L..DEDUPE_WINDOW_MS
        }
        if (recentDup != null) return existing
        return (listOf(entry) + existing).take(maxEntries)
    }
}

object DnsBootPrefs {
    private const val PREF_NAME = "sakeaura_dns_boot"
    private const val KEY_AUTO_START = "dns_vpn_auto_start"
    private const val KEY_PROVIDER = "dns_provider"
    private const val KEY_BLOCKLIST = "dns_custom_blocklist"
    private const val KEY_ALLOWLIST = "dns_custom_allowlist"
    private const val KEY_PRIVATE_DNS_AUTO_RESTORE = "private_dns_auto_restore"
    private const val KEY_AUTO_RESTORE_COUNT = "private_dns_auto_restore_count"
    private const val KEY_AUTO_RESTORE_LAST_MS = "private_dns_auto_restore_last_ms"

    fun setAutoStart(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_START, enabled)
            .apply()
    }

    fun isAutoStartEnabled(context: Context): Boolean {
        return context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUTO_START, false)
    }

    fun setPrivateDnsAutoRestore(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PRIVATE_DNS_AUTO_RESTORE, enabled)
            .apply()
    }

    fun isPrivateDnsAutoRestoreEnabled(context: Context): Boolean {
        return context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_PRIVATE_DNS_AUTO_RESTORE, true)
    }

    fun recordAutoRestoreEvent(context: Context, timestampMillis: Long): PrivateDnsRestoreStats {
        val sp = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val nextCount = sp.getInt(KEY_AUTO_RESTORE_COUNT, 0) + 1
        sp.edit()
            .putInt(KEY_AUTO_RESTORE_COUNT, nextCount)
            .putLong(KEY_AUTO_RESTORE_LAST_MS, timestampMillis)
            .apply()
        return PrivateDnsRestoreStats(restoreCount = nextCount, lastRestoredAtMillis = timestampMillis)
    }

    fun readAutoRestoreStats(context: Context): PrivateDnsRestoreStats {
        val sp = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return PrivateDnsRestoreStats(
            restoreCount = sp.getInt(KEY_AUTO_RESTORE_COUNT, 0),
            lastRestoredAtMillis = sp.getLong(KEY_AUTO_RESTORE_LAST_MS, 0L)
        )
    }

    fun saveProvider(context: Context, provider: StrictDnsProvider) {
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PROVIDER, provider.name)
            .apply()
    }

    fun readProvider(context: Context): StrictDnsProvider {
        val raw = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PROVIDER, StrictDnsProvider.CLEANBROWSING_ADULT.name)
        return runCatching { StrictDnsProvider.valueOf(raw ?: StrictDnsProvider.CLEANBROWSING_ADULT.name) }
            .getOrDefault(StrictDnsProvider.CLEANBROWSING_ADULT)
    }

    fun syncCustomRules(context: Context, allowlist: Set<String>, blocklist: Set<String>) {
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_ALLOWLIST, allowlist.toSet())
            .putStringSet(KEY_BLOCKLIST, blocklist.toSet())
            .apply()
    }

    fun loadCustomRulesIntoDetector(context: Context) {
        val sp = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val allow = sp.getStringSet(KEY_ALLOWLIST, emptySet()).orEmpty()
        val block = sp.getStringSet(KEY_BLOCKLIST, emptySet()).orEmpty()
        if (allow.isNotEmpty() || block.isNotEmpty()) {
            ProxyAndSafetyDetector.updateCustomRules(allow, block)
        }
    }
}

object DnsPacketFilter {

    fun parseIpv4UdpDnsQuery(packet: ByteArray, length: Int): ParsedDnsQuery? {
        if (length < 20 + 8 + 12) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4) return null
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 8 + 12) return null
        val protocol = packet[9].toInt() and 0xFF
        if (protocol != 17) return null // UDP only

        val dstPort = readUInt16(packet, ihl + 2)
        if (dstPort != 53) return null

        val udpLength = readUInt16(packet, ihl + 4)
        if (udpLength < 8 + 12) return null
        val dnsOffset = ihl + 8
        val dnsLength = (udpLength - 8).coerceAtMost(length - dnsOffset)
        if (dnsLength < 12) return null

        val qdCount = readUInt16(packet, dnsOffset + 4)
        if (qdCount < 1) return null

        val (domain, afterName) = parseDomainName(packet, dnsOffset, dnsOffset + dnsLength, dnsOffset + 12)
            ?: return null
        val questionEndOffset = afterName + 4 // QTYPE (2) + QCLASS (2)
        if (questionEndOffset > dnsOffset + dnsLength) return null

        return ParsedDnsQuery(
            domain = domain.lowercase(Locale.US).trimEnd('.'),
            ipHeaderLen = ihl,
            dnsOffset = dnsOffset,
            dnsLength = dnsLength,
            questionEndOffset = questionEndOffset
        )
    }

    fun buildNxDomainResponse(queryPacket: ByteArray, parsed: ParsedDnsQuery): ByteArray {
        val questionLen = parsed.questionEndOffset - (parsed.dnsOffset + 12)
        val dnsRespLen = 12 + questionLen
        val out = buildIpv4UdpFrame(queryPacket, parsed.ipHeaderLen, dnsRespLen)

        val d = parsed.ipHeaderLen + 8
        // Copy Transaction ID
        out[d] = queryPacket[parsed.dnsOffset]
        out[d + 1] = queryPacket[parsed.dnsOffset + 1]
        // Flags: QR=1, Opcode=0, AA=0, TC=0, RD=1, RA=1, Z=0, RCODE=3 (NXDOMAIN)
        out[d + 2] = 0x81.toByte()
        out[d + 3] = 0x83.toByte()
        // QDCOUNT = 1, ANCOUNT = 0, NSCOUNT = 0, ARCOUNT = 0
        out[d + 4] = 0x00; out[d + 5] = 0x01
        out[d + 6] = 0x00; out[d + 7] = 0x00
        out[d + 8] = 0x00; out[d + 9] = 0x00
        out[d + 10] = 0x00; out[d + 11] = 0x00
        System.arraycopy(queryPacket, parsed.dnsOffset + 12, out, d + 12, questionLen)
        return out
    }

    fun wrapDnsReply(
        queryPacket: ByteArray,
        parsed: ParsedDnsQuery,
        dnsReply: ByteArray,
        dnsReplyLength: Int
    ): ByteArray {
        val out = buildIpv4UdpFrame(queryPacket, parsed.ipHeaderLen, dnsReplyLength)
        System.arraycopy(dnsReply, 0, out, parsed.ipHeaderLen + 8, dnsReplyLength)
        return out
    }

    private fun buildIpv4UdpFrame(
        queryPacket: ByteArray,
        ipHeaderLen: Int,
        dnsPayloadLen: Int
    ): ByteArray {
        val udpLen = 8 + dnsPayloadLen
        val totalLen = ipHeaderLen + udpLen
        val out = ByteArray(totalLen)

        // Copy original IP header and swap src/dst addresses
        System.arraycopy(queryPacket, 0, out, 0, ipHeaderLen)
        System.arraycopy(queryPacket, 12, out, 16, 4) // old src -> new dst
        System.arraycopy(queryPacket, 16, out, 12, 4) // old dst -> new src
        writeUInt16(out, 2, totalLen)
        writeUInt16(out, 10, 0) // clear checksum before recomputing
        val ipChecksum = computeIpv4Checksum(out, ipHeaderLen)
        writeUInt16(out, 10, ipChecksum)

        // Swap UDP ports
        val u = ipHeaderLen
        out[u] = queryPacket[u + 2]
        out[u + 1] = queryPacket[u + 3]
        out[u + 2] = queryPacket[u]
        out[u + 3] = queryPacket[u + 1]
        writeUInt16(out, u + 4, udpLen)
        writeUInt16(out, u + 6, 0) // UDP checksum optional on IPv4
        return out
    }

    private fun parseDomainName(
        buf: ByteArray,
        dnsStart: Int,
        dnsEnd: Int,
        startOffset: Int
    ): Pair<String, Int>? {
        val labels = mutableListOf<String>()
        var pos = startOffset
        var endPosAfterName = -1
        var jumped = false
        var jumps = 0

        while (pos in dnsStart until dnsEnd && jumps < 16) {
            val len = buf[pos].toInt() and 0xFF
            if (len == 0) {
                if (!jumped) endPosAfterName = pos + 1
                break
            }
            if ((len and 0xC0) == 0xC0) {
                if (pos + 1 >= dnsEnd) return null
                val ptr = ((len and 0x3F) shl 8) or (buf[pos + 1].toInt() and 0xFF)
                val target = dnsStart + ptr
                if (target !in dnsStart until dnsEnd) return null
                if (!jumped) endPosAfterName = pos + 2
                jumped = true
                jumps++
                pos = target
                continue
            }
            if (len > 63 || pos + 1 + len > dnsEnd) return null
            val label = String(buf, pos + 1, len, Charsets.US_ASCII)
            labels.add(label)
            pos += 1 + len
        }
        if (labels.isEmpty() || endPosAfterName == -1) return null
        val fullName = labels.joinToString(".")
        if (fullName.length > 253) return null
        return fullName to endPosAfterName
    }

    private fun computeIpv4Checksum(header: ByteArray, length: Int): Int {
        var sum = 0
        var i = 0
        while (i < length) {
            if (i != 10) {
                val word = ((header[i].toInt() and 0xFF) shl 8) or (header[i + 1].toInt() and 0xFF)
                sum += word
                if ((sum and 0x10000) != 0) {
                    sum = (sum and 0xFFFF) + 1
                }
            }
            i += 2
        }
        return sum.inv() and 0xFFFF
    }

    private fun readUInt16(buf: ByteArray, offset: Int): Int {
        return ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)
    }

    private fun writeUInt16(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 1] = (value and 0xFF).toByte()
    }
}

class SakeAuraDnsVpnService : VpnService() {

    private var vpnInterface: ParcelFileDescriptor? = null
    private var serviceScope: CoroutineScope? = null
    private var tunnelJob: Job? = null
    @Volatile
    private var activeProvider: StrictDnsProvider = StrictDnsProvider.CLEANBROWSING_ADULT

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopVpnTunnel()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                DnsBootPrefs.loadCustomRulesIntoDetector(applicationContext)
                val providerName = intent?.getStringExtra(EXTRA_DNS_PROVIDER)
                activeProvider = StrictDnsProvider.entries.firstOrNull { it.name == providerName }
                    ?: DnsBootPrefs.readProvider(applicationContext)
                DnsBootPrefs.saveProvider(applicationContext, activeProvider)
                PrivateDnsWatchdog.registerSettingsObserver(applicationContext)
                PrivateDnsWatchdog.checkAndRestoreIfNeeded(applicationContext)
                startVpnTunnel()
                return START_STICKY
            }
        }
    }

    override fun onRevoke() {
        stopVpnTunnel()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopVpnTunnel()
        super.onDestroy()
    }

    private fun startVpnTunnel() {
        if (tunnelJob?.isActive == true) return
        ensureNotificationChannel()
        startForeground(NOTIFICATION_ID, buildStatusNotification())

        val descriptor = runCatching {
            Builder()
                .setSession("SakeAura DNS Shield")
                .addAddress("10.214.0.1", 32)
                .addDnsServer("10.214.0.2")
                .addRoute("10.214.0.2", 32)
                .setMtu(1500)
                .setBlocking(true)
                .establish()
        }.getOrNull()

        if (descriptor == null) {
            _isRunning.value = false
            stopSelf()
            return
        }

        vpnInterface = descriptor
        _isRunning.value = true
        _activeProviderState.value = activeProvider

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        serviceScope = scope
        tunnelJob = scope.launch {
            val input = FileInputStream(descriptor.fileDescriptor)
            val output = FileOutputStream(descriptor.fileDescriptor)
            val buf = ByteArray(2048)
            val upstreamAddress = runCatching { InetAddress.getByName(activeProvider.ipv4Primary) }.getOrNull()

            while (isActive) {
                val len = runCatching { input.read(buf) }.getOrDefault(-1)
                if (len <= 0) break

                val packetCopy = buf.copyOf(len)
                val parsed = DnsPacketFilter.parseIpv4UdpDnsQuery(packetCopy, len) ?: continue

                val domain = parsed.domain
                val safety = ProxyAndSafetyDetector.evaluateUrl("https://$domain/")
                if (safety.isBlocked) {
                    val nx = DnsPacketFilter.buildNxDomainResponse(packetCopy, parsed)
                    synchronized(output) {
                        runCatching { output.write(nx) }
                    }
                    _blockedQueriesCount.value = _blockedQueriesCount.value + 1
                    val entry = DnsBlockedLogEntry(
                        domain = domain,
                        categoryLabel = safety.category?.label ?: "Blocked",
                        timestampMillis = System.currentTimeMillis()
                    )
                    _recentBlockedLogs.value = DnsBlockedLogBuffer.prependBounded(
                        existing = _recentBlockedLogs.value,
                        entry = entry
                    )
                    continue
                }

                if (upstreamAddress == null) continue
                launch {
                    runCatching {
                        DatagramSocket().use { socket ->
                            protect(socket)
                            socket.soTimeout = 3500
                            val queryBytes = packetCopy.copyOfRange(
                                parsed.dnsOffset,
                                parsed.dnsOffset + parsed.dnsLength
                            )
                            socket.send(DatagramPacket(queryBytes, queryBytes.size, upstreamAddress, 53))
                            val replyBuf = ByteArray(1500)
                            val replyPacket = DatagramPacket(replyBuf, replyBuf.size)
                            socket.receive(replyPacket)
                            if (replyPacket.length >= 12) {
                                val wrapped = DnsPacketFilter.wrapDnsReply(
                                    queryPacket = packetCopy,
                                    parsed = parsed,
                                    dnsReply = replyPacket.data,
                                    dnsReplyLength = replyPacket.length
                                )
                                synchronized(output) {
                                    runCatching { output.write(wrapped) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun stopVpnTunnel() {
        PrivateDnsWatchdog.unregisterSettingsObserver(applicationContext)
        tunnelJob?.cancel()
        tunnelJob = null
        serviceScope?.cancel()
        serviceScope = null
        runCatching { vpnInterface?.close() }
        vpnInterface = null
        _isRunning.value = false
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
                mgr.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "DNS Protection",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Shows when SakeAura device-wide DNS filtering is active"
                    }
                )
            }
        }
    }

    private fun buildStatusNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("SakeAura DNS Shield Active")
            .setContentText("Filtering DNS via ${activeProvider.displayName}")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val ACTION_START = "com.example.shield.action.START_DNS_VPN"
        const val ACTION_STOP = "com.example.shield.action.STOP_DNS_VPN"
        const val EXTRA_DNS_PROVIDER = "dns_provider"
        private const val CHANNEL_ID = "sakeaura_dns_vpn"
        private const val NOTIFICATION_ID = 4102

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _blockedQueriesCount = MutableStateFlow(0)
        val blockedQueriesCount: StateFlow<Int> = _blockedQueriesCount.asStateFlow()

        private val _activeProviderState = MutableStateFlow(StrictDnsProvider.CLEANBROWSING_ADULT)
        val activeProviderState: StateFlow<StrictDnsProvider> = _activeProviderState.asStateFlow()

        private val _recentBlockedLogs = MutableStateFlow<List<DnsBlockedLogEntry>>(emptyList())
        val recentBlockedLogs: StateFlow<List<DnsBlockedLogEntry>> = _recentBlockedLogs.asStateFlow()

        fun seedBlockedLogs(entries: List<DnsBlockedLogEntry>) {
            if (_recentBlockedLogs.value.isEmpty() && entries.isNotEmpty()) {
                _recentBlockedLogs.value = entries.take(DnsBlockedLogBuffer.MAX_ENTRIES)
            }
        }

        fun clearBlockedLogs() {
            _recentBlockedLogs.value = emptyList()
        }

        fun start(context: Context, provider: StrictDnsProvider) {
            val intent = Intent(context, SakeAuraDnsVpnService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_DNS_PROVIDER, provider.name)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, SakeAuraDnsVpnService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
