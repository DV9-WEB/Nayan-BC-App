package com.nayanbc.blocker

import android.app.*
import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.os.Build
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class BlockVpnService : VpnService() {
    companion object {
        const val ACTION_START = "com.nayanbc.blocker.START"
        const val ACTION_STOP = "com.nayanbc.blocker.STOP"
        @Volatile var running = false
    }

    private var tun: ParcelFileDescriptor? = null
    private val alive = AtomicBoolean(false)
    private val dnsIp = byteArrayOf(10, 111, 0, 2)
    private val localIp = byteArrayOf(10, 111, 0, 1)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopVpn()
            return START_NOT_STICKY
        }
        startForeground(7, notification())
        if (!alive.get()) startVpn()
        return START_STICKY
    }

    private fun notification(): Notification {
        val channel = "nayan_bc_vpn"
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(channel, "Nayan BC protection", NotificationManager.IMPORTANCE_LOW))
        }
        return Notification.Builder(this, channel)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Nayan BC is active")
            .setContentText("Filtering selected domains")
            .setOngoing(true)
            .build()
    }

    private fun startVpn() {
        try {
            tun = Builder()
                .setSession("Nayan BC")
                .addAddress("10.111.0.1", 32)
                .addDnsServer("10.111.0.2")
                .addRoute("10.111.0.2", 32)
                .setMtu(1500)
                .establish()
            val fd = tun ?: return
            alive.set(true)
            running = true
            thread(name = "NayanBC-DNS") {
                val input = FileInputStream(fd.fileDescriptor)
                val output = FileOutputStream(fd.fileDescriptor)
                val buffer = ByteArray(32767)
                while (alive.get()) {
                    try {
                        val n = input.read(buffer)
                        if (n <= 0) continue
                        val packet = buffer.copyOf(n)
                        handlePacket(packet)?.let { response ->
                            output.write(response)
                            output.flush()
                        }
                    } catch (_: Exception) {
                        if (alive.get()) Thread.sleep(30)
                    }
                }
            }
        } catch (_: Exception) {
            stopVpn()
        }
    }

    private fun handlePacket(p: ByteArray): ByteArray? {
        if (p.size < 28 || (p[0].toInt() ushr 4 and 0xF) != 4) return null
        val ihl = (p[0].toInt() and 0x0F) * 4
        if (ihl < 20 || p.size < ihl + 8 || p[9].toInt() != 17) return null // IPv4 UDP only
        val destPort = u16(p, ihl + 2)
        if (destPort != 53) return null
        val dnsLen = u16(p, ihl + 4) - 8
        if (dnsLen < 12 || p.size < ihl + 8 + dnsLen) return null
        val query = p.copyOfRange(ihl + 8, ihl + 8 + dnsLen)
        val name = readQName(query) ?: return null
        val blocked = getSharedPreferences("nayan_bc", MODE_PRIVATE)
            .getStringSet("domains", emptySet()).orEmpty()
            .any { name == it || name.endsWith(".$it") }

        val answer = if (blocked) nxdomain(query) else forwardDns(query) ?: return null
        return buildIpv4UdpReply(p, ihl, answer)
    }

    private fun readQName(q: ByteArray): String? {
        if (q.size < 17) return null
        var i = 12
        val labels = mutableListOf<String>()
        while (i < q.size) {
            val len = q[i++].toInt() and 255
            if (len == 0) break
            if ((len and 0xC0) != 0 || len > 63 || i + len > q.size) return null
            labels.add(String(q, i, len, Charsets.US_ASCII).lowercase())
            i += len
        }
        return labels.takeIf { it.isNotEmpty() }?.joinToString(".")
    }

    private fun nxdomain(q: ByteArray): ByteArray {
        val r = q.copyOf()
        r[2] = 0x81.toByte()
        r[3] = 0x83.toByte() // response + recursion available + NXDOMAIN
        r[6] = 0; r[7] = 0
        r[8] = 0; r[9] = 0
        r[10] = 0; r[11] = 0
        return r
    }

    private fun forwardDns(q: ByteArray): ByteArray? {
        return try {
            val socket = DatagramSocket()
            protect(socket)
            socket.soTimeout = 2200
            val target = InetAddress.getByName("1.1.1.1")
            socket.send(DatagramPacket(q, q.size, target, 53))
            val buf = ByteArray(4096)
            val packet = DatagramPacket(buf, buf.size)
            socket.receive(packet)
            socket.close()
            packet.data.copyOf(packet.length)
        } catch (_: Exception) { null }
    }

    private fun buildIpv4UdpReply(original: ByteArray, ihl: Int, dns: ByteArray): ByteArray {
        val udpLen = 8 + dns.size
        val total = 20 + udpLen
        val out = ByteArray(total)
        out[0] = 0x45
        out[1] = 0
        put16(out, 2, total)
        put16(out, 4, 0)
        put16(out, 6, 0x4000)
        out[8] = 64
        out[9] = 17
        // source = DNS virtual IP, destination = original client
        System.arraycopy(original, 16, out, 12, 4)
        System.arraycopy(original, 12, out, 16, 4)
        put16(out, 10, checksum(out, 0, 20))
        put16(out, 20, u16(original, ihl + 2))
        put16(out, 22, u16(original, ihl))
        put16(out, 24, udpLen)
        put16(out, 26, 0)
        System.arraycopy(dns, 0, out, 28, dns.size)
        return out
    }

    private fun checksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var i = offset
        while (i < offset + length) {
            val hi = data[i].toInt() and 255
            val lo = if (i + 1 < offset + length) data[i + 1].toInt() and 255 else 0
            sum += (hi shl 8) or lo
            i += 2
        }
        while ((sum shr 16) != 0L) sum = (sum and 0xffff) + (sum shr 16)
        return sum.inv().toInt() and 0xffff
    }

    private fun u16(b: ByteArray, i: Int) = ((b[i].toInt() and 255) shl 8) or (b[i + 1].toInt() and 255)
    private fun put16(b: ByteArray, i: Int, v: Int) { b[i] = (v shr 8).toByte(); b[i + 1] = v.toByte() }

    private fun stopVpn() {
        alive.set(false)
        running = false
        try { tun?.close() } catch (_: Exception) {}
        tun = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() { stopVpn(); super.onRevoke() }
    override fun onDestroy() { stopVpn(); super.onDestroy() }
}
