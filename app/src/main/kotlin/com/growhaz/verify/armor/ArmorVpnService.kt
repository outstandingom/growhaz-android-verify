package com.growhaz.verify.armor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.growhaz.verify.MainActivity
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Local DNS-only Android VpnService.
 * Only DNS requests (10.111.222.2:53) enter the TUN interface so regular HTTPS/TCP/5G traffic
 * continues at full native speed while GrowHaz Mobile Armor logs outgoing domains and blocks threats.
 */
class ArmorVpnService : VpnService() {

    companion object {
        const val ACTION_START = "com.growhaz.verify.armor.START"
        const val ACTION_STOP = "com.growhaz.verify.armor.STOP"
        const val ACTION_RELOAD = "com.growhaz.verify.armor.RELOAD"
        private const val CHANNEL_ID = "growhaz_armor"
        private const val NOTIF_ID = 7001
        private const val VPN_ADDR = "10.111.222.1"
        private const val VPN_DNS = "10.111.222.2"
        private val UPSTREAM_SERVERS = listOf("8.8.8.8", "1.1.1.1", "9.9.9.9")

        private val ESSENTIAL_BYPASS_PACKAGES = listOf(
            "com.google.android.gms",             // Google Play Services (FCM push, Google 2FA, OTP Retriever)
            "com.google.android.gsf",             // Google Services Framework
            "com.google.android.apps.messaging",  // Google Messages (SMS & RCS OTPs)
            "com.google.android.ims",             // Carrier Services (RCS & SMS)
            "com.android.mms",
            "com.android.messaging",
            "com.samsung.android.messaging",
            "com.oneplus.mms",
            "com.miui.mms",
            "com.vivo.message",
            "com.coloros.mms",
            "com.android.phone",
            "com.android.providers.telephony",
            "com.android.server.telecom",
            "com.google.android.dialer",
            "com.whatsapp",
            "com.whatsapp.w4b",
            "org.telegram.messenger",
        )
    }

    private var vpnInterface: ParcelFileDescriptor? = null
    private val running = AtomicBoolean(false)
    private var loopThread: Thread? = null
    private val dnsPool = Executors.newFixedThreadPool(16)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ArmorStore.init(applicationContext)
        return when (intent?.action) {
            ACTION_STOP -> {
                stopGuard()
                stopSelf()
                START_NOT_STICKY
            }
            ACTION_RELOAD -> {
                if (running.get()) {
                    stopGuard()
                    startGuard()
                }
                START_STICKY
            }
            else -> {
                startGuard()
                START_STICKY
            }
        }
    }

    private fun startGuard() {
        if (running.getAndSet(true)) return
        createNotificationChannel()
        startForeground(NOTIF_ID, buildNotification("Monitoring outgoing DNS traffic & blocking threats"))

        val pfd = runCatching {
            Builder()
                .setSession("GrowHaz Mobile Armor")
                .addAddress(VPN_ADDR, 30)
                .addDnsServer(VPN_DNS)
                .addRoute(VPN_DNS, 32)
                .setMtu(1500)
                .allowBypass()
                .apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        setMetered(false)
                    }
                    runCatching { addDisallowedApplication(packageName) }
                    if (ArmorStore.protectEssential.value) {
                        ESSENTIAL_BYPASS_PACKAGES.forEach { pkg ->
                            runCatching { addDisallowedApplication(pkg) }
                        }
                    }
                }
                .establish()
        }.getOrNull()

        if (pfd == null) {
            running.set(false)
            ArmorStore.setVpnRunning(false)
            stopSelf()
            return
        }

        vpnInterface = pfd
        ArmorStore.setVpnRunning(true)

        loopThread = Thread({ runPacketLoop(pfd) }, "GrowHazArmorDnsLoop").apply {
            isDaemon = true
            start()
        }
    }

    private fun runPacketLoop(pfd: ParcelFileDescriptor) {
        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)
        val writeLock = Any()
        val buffer = ByteArray(32767)

        try {
            while (running.get()) {
                val len = input.read(buffer)
                if (len <= 0) {
                    Thread.sleep(10)
                    continue
                }
                if (len < 28) continue

                // IPv4 check
                val version = (buffer[0].toInt() ushr 4) and 0x0F
                if (version != 4) continue
                val ihl = (buffer[0].toInt() and 0x0F) * 4
                if (ihl < 20 || len < ihl + 8) continue
                val proto = buffer[9].toInt() and 0xFF
                if (proto != 17) continue // UDP only

                val dstPort = ((buffer[ihl + 2].toInt() and 0xFF) shl 8) or (buffer[ihl + 3].toInt() and 0xFF)
                if (dstPort != 53) continue

                val udpLen = ((buffer[ihl + 4].toInt() and 0xFF) shl 8) or (buffer[ihl + 5].toInt() and 0xFF)
                val dnsOffset = ihl + 8
                val dnsLen = (udpLen - 8).coerceAtMost(len - dnsOffset)
                if (dnsLen < 12) continue

                val reqPacket = buffer.copyOf(len)
                val dnsQuery = reqPacket.copyOfRange(dnsOffset, dnsOffset + dnsLen)
                val (domain, qType) = parseDnsQuestion(dnsQuery)
                val decision = ArmorStore.evaluateDomain(domain)

                if (domain.isNotBlank()) {
                    ArmorStore.recordEvent(
                        domain = domain,
                        blocked = decision.blocked,
                        category = decision.category,
                        reason = decision.reason,
                        dataTransferred = decision.dataTransferred,
                        queryType = qType,
                    )
                }

                if (decision.blocked) {
                    val nxPayload = buildNxDomainResponse(dnsQuery)
                    val respPkt = wrapIpv4UdpResponse(reqPacket, ihl, nxPayload)
                    synchronized(writeLock) {
                        runCatching { output.write(respPkt) }
                    }
                } else {
                    dnsPool.execute {
                        val upstreamResp = forwardDnsUpstream(dnsQuery) ?: return@execute
                        val respPkt = wrapIpv4UdpResponse(reqPacket, ihl, upstreamResp)
                        synchronized(writeLock) {
                            runCatching { output.write(respPkt) }
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Expected when TUN descriptor is closed on stop
        } finally {
            ArmorStore.setVpnRunning(false)
        }
    }

    private fun forwardDnsUpstream(dnsQuery: ByteArray): ByteArray? {
        for (ip in UPSTREAM_SERVERS) {
            val socket = DatagramSocket()
            try {
                if (!protect(socket)) {
                    socket.close()
                    continue
                }
                socket.soTimeout = 1500
                val addr = InetAddress.getByName(ip)
                val outPkt = DatagramPacket(dnsQuery, dnsQuery.size, addr, 53)
                socket.send(outPkt)

                val recvBuf = ByteArray(4096)
                val inPkt = DatagramPacket(recvBuf, recvBuf.size)
                socket.receive(inPkt)
                return recvBuf.copyOf(inPkt.length)
            } catch (_: Exception) {
                // try fallback DNS
            } finally {
                runCatching { socket.close() }
            }
        }
        return null
    }

    private fun parseDnsQuestion(dns: ByteArray): Pair<String, String> {
        if (dns.size < 13) return "" to "DNS"
        val labels = mutableListOf<String>()
        var idx = 12
        var guard = 0
        while (idx < dns.size && guard++ < 64) {
            val len = dns[idx].toInt() and 0xFF
            if (len == 0) {
                idx += 1
                break
            }
            if ((len and 0xC0) == 0xC0) { // compression pointer
                idx += 2
                break
            }
            if (idx + 1 + len > dns.size) break
            labels.add(String(dns, idx + 1, len, Charsets.US_ASCII))
            idx += 1 + len
        }
        val qType = if (idx + 1 < dns.size) {
            when (((dns[idx].toInt() and 0xFF) shl 8) or (dns[idx + 1].toInt() and 0xFF)) {
                1 -> "A"
                28 -> "AAAA"
                65 -> "HTTPS"
                16 -> "TXT"
                5 -> "CNAME"
                15 -> "MX"
                else -> "DNS"
            }
        } else {
            "DNS"
        }
        return labels.joinToString(".") to qType
    }

    private fun buildNxDomainResponse(query: ByteArray): ByteArray {
        val resp = query.copyOf()
        if (resp.size >= 12) {
            // QR = 1 (response), preserve OPCODE & RD
            resp[2] = ((resp[2].toInt() and 0x79) or 0x80).toByte()
            // RA = 1, RCODE = 3 (NXDOMAIN)
            resp[3] = ((resp[3].toInt() and 0x00) or 0x83).toByte()
            // ANCOUNT = 0, NSCOUNT = 0, ARCOUNT = 0
            resp[6] = 0; resp[7] = 0
            resp[8] = 0; resp[9] = 0
            resp[10] = 0; resp[11] = 0
        }
        return resp
    }

    private fun wrapIpv4UdpResponse(req: ByteArray, reqIhl: Int, dnsPayload: ByteArray): ByteArray {
        val ipHdrLen = 20
        val udpLen = 8 + dnsPayload.size
        val totalLen = ipHdrLen + udpLen
        val out = ByteArray(totalLen)
        val bb = ByteBuffer.wrap(out)

        // IPv4 Header
        out[0] = 0x45.toByte() // version 4, IHL 5 (20 bytes)
        out[1] = 0
        bb.putShort(2, totalLen.toShort())
        bb.putShort(4, 0)
        bb.putShort(6, 0)
        out[8] = 64.toByte() // TTL
        out[9] = 17.toByte() // UDP
        bb.putShort(10, 0) // checksum placeholder

        // Swap source <-> destination IPv4 addresses
        System.arraycopy(req, 16, out, 12, 4)
        System.arraycopy(req, 12, out, 16, 4)

        // Compute IPv4 header checksum
        val csum = ipv4Checksum(out, ipHdrLen)
        bb.putShort(10, csum.toShort())

        // UDP Header (swap src <-> dst ports)
        out[ipHdrLen] = req[reqIhl + 2]
        out[ipHdrLen + 1] = req[reqIhl + 3]
        out[ipHdrLen + 2] = req[reqIhl]
        out[ipHdrLen + 3] = req[reqIhl + 1]
        bb.putShort(ipHdrLen + 4, udpLen.toShort())
        bb.putShort(ipHdrLen + 6, 0) // checksum optional for UDP over IPv4

        // DNS Payload
        System.arraycopy(dnsPayload, 0, out, ipHdrLen + 8, dnsPayload.size)
        return out
    }

    private fun ipv4Checksum(buf: ByteArray, len: Int): Int {
        var sum = 0L
        var i = 0
        while (i < len) {
            val word = ((buf[i].toInt() and 0xFF) shl 8) or (buf[i + 1].toInt() and 0xFF)
            sum += word
            if ((sum and 0xFFFF0000L) != 0L) {
                sum = (sum and 0xFFFFL) + (sum ushr 16)
            }
            i += 2
        }
        return (sum.inv() and 0xFFFFL).toInt()
    }

    private fun stopGuard() {
        running.set(false)
        ArmorStore.setVpnRunning(false)
        runCatching { vpnInterface?.close() }
        vpnInterface = null
        runCatching { loopThread?.interrupt() }
        loopThread = null
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onRevoke() {
        stopGuard()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopGuard()
        dnsPool.shutdownNow()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "GrowHaz Mobile Armor",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Local DNS outgoing data monitor and domain blocker"
            }
            mgr.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("GrowHaz Mobile Armor Active")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()
    }
}
