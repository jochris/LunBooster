package com.jochris.lunbooster.system

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.AdbStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

internal data class AdbPairResult(
    val success: Boolean,
    val host: String = "",
    val errorMessage: String? = null
)

internal data class AdbShellResult(
    val connected: Boolean,
    val executed: Boolean,
    val host: String = "",
    val port: Int = 0,
    val output: String = "",
    val errorMessage: String? = null
)

private class LunAdbConnectionManager(
    private val privateKey: PrivateKey,
    private val certificate: Certificate
) : AbsAdbConnectionManager() {

    init {
        setApi(Build.VERSION.SDK_INT)
        setTimeout(8, TimeUnit.SECONDS)
    }

    override fun getPrivateKey(): PrivateKey = privateKey

    override fun getCertificate(): Certificate = certificate

    override fun getDeviceName(): String = "LunBooster"
}

internal object AdbProtocolClient {

    private const val PRIVATE_KEY_FILE = "lun_adb_rsa.pk8"
    private const val PUBLIC_KEY_FILE = "lun_adb_rsa.pub"
    private const val CERT_FILE = "lun_adb_cert.der"

    @Volatile
    private var cachedManager: LunAdbConnectionManager? = null
    private val managerLock = Any()

    private fun getOrCreateManager(context: Context): LunAdbConnectionManager? {
        cachedManager?.let { return it }
        synchronized(managerLock) {
            cachedManager?.let { return it }
            val (keyPair, cert) = ensureKeyPairAndCertificate(context.applicationContext) ?: return null
            val created = LunAdbConnectionManager(keyPair.private, cert)
            cachedManager = created
            return created
        }
    }

    fun getDeviceLocalIpv4Addresses(): Set<String> {
        val result = linkedSetOf("127.0.0.1")
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLinkLocalAddress) {
                        val ip = addr.hostAddress
                        if (!ip.isNullOrBlank()) {
                            result.add(ip)
                        }
                    }
                }
            }
        }
        return result
    }

    fun buildCandidateHosts(preferredHost: String? = null): List<String> {
        val ordered = linkedSetOf<String>()
        if (!preferredHost.isNullOrBlank()) {
            ordered.add(preferredHost.trim())
        }
        ordered.add("127.0.0.1")
        ordered.addAll(getDeviceLocalIpv4Addresses())
        return ordered.toList()
    }

    fun probePort(host: String, port: Int, timeoutMs: Int = 500): Boolean {
        if (port !in 1024..65535 || host.isBlank()) return false
        return runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
                true
            }
        }.getOrDefault(false)
    }

    fun probeLocalPort(port: Int, timeoutMs: Int = 550): Boolean {
        if (port !in 1024..65535) return false
        for (host in buildCandidateHosts()) {
            if (probePort(host, port, timeoutMs)) return true
        }
        return false
    }

    fun pairWirelessAdb(
        context: Context,
        preferredHost: String?,
        pairingPort: Int,
        pairingCode: String
    ): AdbPairResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return AdbPairResult(
                success = false,
                errorMessage = "Wireless ADB pairing requires Android 11+"
            )
        }
        if (pairingPort !in 1024..65535) {
            return AdbPairResult(
                success = false,
                errorMessage = "Invalid pairing port: $pairingPort"
            )
        }
        val manager = getOrCreateManager(context)
            ?: return AdbPairResult(
                success = false,
                errorMessage = "Failed to initialize ADB RSA key & certificate"
            )

        val candidates = buildCandidateHosts(preferredHost)
        var lastError: String? = null

        for (host in candidates) {
            if (!probePort(host, pairingPort, timeoutMs = 600)) {
                continue
            }
            val attempt = runCatching {
                manager.pair(host, pairingPort, pairingCode)
            }
            if (attempt.isSuccess && attempt.getOrDefault(false)) {
                return AdbPairResult(success = true, host = host)
            }
            val ex = attempt.exceptionOrNull()
            lastError = ex?.message?.takeIf { it.isNotBlank() }
                ?: ex?.javaClass?.simpleName
                ?: "Pairing rejected by adbd"
        }

        return AdbPairResult(
            success = false,
            errorMessage = lastError ?: "Pairing port $pairingPort unreachable"
        )
    }

    fun executeEphemeralShell(
        context: Context,
        preferredHost: String?,
        preferredPort: Int,
        shellCommand: String,
        allowAutoConnectFallback: Boolean = true
    ): AdbShellResult {
        val manager = getOrCreateManager(context)
            ?: return AdbShellResult(
                connected = false,
                executed = false,
                errorMessage = "Failed to initialize ADB keypair"
            )

        synchronized(managerLock) {
            var connectedHost = ""
            var connectedPort = 0
            var lastError: String? = null

            try {
                // Ensure any stale socket from an earlier call is cleared before connecting
                runCatching { manager.disconnect() }

                var connected = false

                // 1. Try explicit/discovered dynamic port first across local candidate hosts
                if (preferredPort in 1024..65535) {
                    val hosts = buildCandidateHosts(preferredHost)
                    for (host in hosts) {
                        if (!probePort(host, preferredPort, timeoutMs = 450)) continue
                        val res = runCatching {
                            manager.connect(host, preferredPort)
                        }
                        if (res.isSuccess && res.getOrDefault(false) && manager.isConnected) {
                            connected = true
                            connectedHost = host
                            connectedPort = preferredPort
                            break
                        } else {
                            lastError = res.exceptionOrNull()?.message ?: lastError
                        }
                    }
                }

                // 2. Fallback to libadb-android built-in TLS/TCP mDNS autoConnect if port changed
                if (!connected && allowAutoConnectFallback) {
                    val autoRes = runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            manager.connectTls(context.applicationContext, 3500L)
                        } else {
                            manager.autoConnect(context.applicationContext, 3500L)
                        }
                    }
                    if (autoRes.isSuccess && autoRes.getOrDefault(false) && manager.isConnected) {
                        connected = true
                        connectedHost = runCatching { manager.hostAddress }.getOrNull().orEmpty()
                        connectedPort = preferredPort
                    } else {
                        lastError = autoRes.exceptionOrNull()?.message ?: lastError
                    }
                }

                // 3. Final fallback for legacy USB-enabled `adb tcpip 5555` ONLY if dynamic TLS failed
                if (!connected && preferredPort != 5555 && probePort("127.0.0.1", 5555, timeoutMs = 350)) {
                    val tcpRes = runCatching { manager.connect("127.0.0.1", 5555) }
                    if (tcpRes.isSuccess && tcpRes.getOrDefault(false) && manager.isConnected) {
                        connected = true
                        connectedHost = "127.0.0.1"
                        connectedPort = 5555
                    } else {
                        lastError = tcpRes.exceptionOrNull()?.message ?: lastError
                    }
                }

                if (!connected) {
                    return AdbShellResult(
                        connected = false,
                        executed = false,
                        errorMessage = lastError ?: "Wireless Debugging port unreachable"
                    )
                }

                val output = runShellOnConnectedManager(manager, shellCommand)
                return AdbShellResult(
                    connected = true,
                    executed = true,
                    host = connectedHost,
                    port = connectedPort,
                    output = output
                )
            } catch (t: Throwable) {
                return AdbShellResult(
                    connected = false,
                    executed = false,
                    errorMessage = t.message ?: t.javaClass.simpleName
                )
            } finally {
                // Zero-daemon on-demand mode: always close socket immediately after batch completes
                runCatching { manager.disconnect() }
            }
        }
    }

    private fun runShellOnConnectedManager(
        manager: AbsAdbConnectionManager,
        shellCommand: String
    ): String {
        val stream: AdbStream = manager.openStream("shell:$shellCommand")
        return stream.use { activeStream ->
            val input = activeStream.openInputStream()
            val buffer = ByteArray(4096)
            val baos = ByteArrayOutputStream()
            val deadlineMs = System.currentTimeMillis() + 6000L
            while (System.currentTimeMillis() < deadlineMs) {
                val read = runCatching { input.read(buffer) }.getOrDefault(-1)
                if (read < 0) break
                if (read > 0) {
                    baos.write(buffer, 0, read)
                    if (baos.size() > 65536) break
                }
            }
            baos.toString(StandardCharsets.UTF_8.name())
        }
    }

    fun collectHeavyBackgroundPackages(
        context: Context,
        excludedPackages: Set<String>
    ): List<String> {
        return runCatching {
            val pm = context.packageManager
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val launchers = pm.queryIntentActivities(homeIntent, 0)
                .mapNotNull { it.activityInfo?.packageName }
                .toSet()

            val installed = pm.getInstalledApplications(0)
            val candidates = mutableListOf<String>()

            for (appInfo in installed) {
                val pkg = appInfo.packageName ?: continue
                if (pkg in excludedPackages || pkg in launchers) continue
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val isUpdatedSystem = (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                val isStopped = (appInfo.flags and ApplicationInfo.FLAG_STOPPED) != 0
                if (isStopped) continue
                if (!isSystem || isUpdatedSystem) {
                    if (!pkg.startsWith("com.android.") &&
                        !pkg.startsWith("com.google.android.inputmethod") &&
                        !pkg.startsWith("com.google.android.gms") &&
                        !pkg.startsWith("com.google.android.gsf")
                    ) {
                        candidates.add(pkg)
                    }
                }
                if (candidates.size >= 18) break
            }
            candidates
        }.getOrDefault(emptyList())
    }

    fun ensureAdbRsaKeyPair(context: Context): KeyPair? {
        return ensureKeyPairAndCertificate(context)?.first
    }

    internal fun ensureKeyPairAndCertificate(context: Context): Pair<KeyPair, X509Certificate>? {
        return runCatching {
            val privFile = File(context.filesDir, PRIVATE_KEY_FILE)
            val pubFile = File(context.filesDir, PUBLIC_KEY_FILE)
            val certFile = File(context.filesDir, CERT_FILE)

            val keyPair: KeyPair = if (privFile.exists() && pubFile.exists()) {
                val kf = KeyFactory.getInstance("RSA")
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privFile.readBytes()))
                val pub = kf.generatePublic(X509EncodedKeySpec(pubFile.readBytes()))
                KeyPair(pub, priv)
            } else {
                val kpg = KeyPairGenerator.getInstance("RSA")
                kpg.initialize(2048, SecureRandom())
                val generated = kpg.generateKeyPair()
                privFile.writeBytes(generated.private.encoded)
                pubFile.writeBytes(generated.public.encoded)
                if (certFile.exists()) certFile.delete()
                generated
            }

            val certFactory = CertificateFactory.getInstance("X.509")
            val certificate: X509Certificate = if (certFile.exists()) {
                val parsed = runCatching {
                    certFactory.generateCertificate(ByteArrayInputStream(certFile.readBytes())) as X509Certificate
                }.getOrNull()
                if (parsed != null && parsed.publicKey == keyPair.public) {
                    parsed
                } else {
                    generateSelfSignedX509Cert(keyPair).also { certFile.writeBytes(it.encoded) }
                }
            } else {
                generateSelfSignedX509Cert(keyPair).also { certFile.writeBytes(it.encoded) }
            }

            keyPair to certificate
        }.getOrNull()
    }

    /**
     * Generates a standards-compliant self-signed X.509 v3 certificate in pure Kotlin ASN.1 DER
     * (SHA256withRSA) with zero external crypto provider dependencies.
     */
    internal fun generateSelfSignedX509Cert(keyPair: KeyPair): X509Certificate {
        val now = System.currentTimeMillis()
        val notBefore = Date(now - 86_400_000L) // -1 day for clock skew tolerance
        val notAfter = Date(now + 10L * 365L * 86_400_000L) // +10 years

        val serialBytes = ByteArray(8).also { SecureRandom().nextBytes(it) }
        val serial = BigInteger(1, serialBytes).let { if (it == BigInteger.ZERO) BigInteger.ONE else it }

        // AlgorithmIdentifier: sha256WithRSAEncryption (1.2.840.113549.1.1.11) + NULL
        val sigAlgId = derSequence(
            derOid(intArrayOf(1, 2, 840, 113549, 1, 1, 11)),
            byteArrayOf(0x05, 0x00)
        )

        // Subject & Issuer: CN=LunBooster
        val commonNameAttr = derSequence(
            derOid(intArrayOf(2, 5, 4, 3)),
            derUtf8String("LunBooster")
        )
        val name = derSequence(derSet(commonNameAttr))

        val validity = derSequence(
            derUtcTime(notBefore),
            derUtcTime(notAfter)
        )

        val subjectPublicKeyInfo: ByteArray = keyPair.public.encoded

        // TBSCertificate
        val tbsCert = derSequence(
            derExplicitTag(0, derInteger(BigInteger.valueOf(2))), // v3 (2)
            derInteger(serial),
            sigAlgId,
            name,
            validity,
            name,
            subjectPublicKeyInfo
        )

        val signer = Signature.getInstance("SHA256withRSA")
        signer.initSign(keyPair.private)
        signer.update(tbsCert)
        val signatureBytes = signer.sign()

        val fullCertDer = derSequence(
            tbsCert,
            sigAlgId,
            derBitString(signatureBytes)
        )

        val certFactory = CertificateFactory.getInstance("X.509")
        return certFactory.generateCertificate(ByteArrayInputStream(fullCertDer)) as X509Certificate
    }

    private fun derLength(length: Int): ByteArray {
        return when {
            length < 0x80 -> byteArrayOf(length.toByte())
            length < 0x100 -> byteArrayOf(0x81.toByte(), length.toByte())
            length < 0x10000 -> byteArrayOf(0x82.toByte(), (length shr 8).toByte(), length.toByte())
            else -> byteArrayOf(
                0x83.toByte(),
                (length shr 16).toByte(),
                (length shr 8).toByte(),
                length.toByte()
            )
        }
    }

    private fun derTlv(tag: Int, content: ByteArray): ByteArray {
        val len = derLength(content.size)
        val out = ByteArray(1 + len.size + content.size)
        out[0] = tag.toByte()
        System.arraycopy(len, 0, out, 1, len.size)
        System.arraycopy(content, 0, out, 1 + len.size, content.size)
        return out
    }

    private fun derSequence(vararg items: ByteArray): ByteArray {
        val baos = ByteArrayOutputStream()
        for (item in items) baos.write(item)
        return derTlv(0x30, baos.toByteArray())
    }

    private fun derSet(vararg items: ByteArray): ByteArray {
        val baos = ByteArrayOutputStream()
        for (item in items) baos.write(item)
        return derTlv(0x31, baos.toByteArray())
    }

    private fun derExplicitTag(tagNumber: Int, content: ByteArray): ByteArray {
        return derTlv(0xA0 or tagNumber, content)
    }

    private fun derInteger(value: BigInteger): ByteArray {
        return derTlv(0x02, value.toByteArray())
    }

    private fun derBitString(bytes: ByteArray): ByteArray {
        val content = ByteArray(bytes.size + 1)
        content[0] = 0x00 // 0 unused bits
        System.arraycopy(bytes, 0, content, 1, bytes.size)
        return derTlv(0x03, content)
    }

    private fun derUtf8String(value: String): ByteArray {
        return derTlv(0x0C, value.toByteArray(StandardCharsets.UTF_8))
    }

    private fun derUtcTime(date: Date): ByteArray {
        val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return derTlv(0x17, fmt.format(date).toByteArray(StandardCharsets.US_ASCII))
    }

    private fun derOid(arcs: IntArray): ByteArray {
        val baos = ByteArrayOutputStream()
        baos.write(arcs[0] * 40 + arcs[1])
        for (i in 2 until arcs.size) {
            var v = arcs[i]
            val stack = IntArray(5)
            var count = 0
            stack[count++] = v and 0x7F
            v = v ushr 7
            while (v > 0) {
                stack[count++] = (v and 0x7F) or 0x80
                v = v ushr 7
            }
            for (j in count - 1 downTo 0) {
                baos.write(stack[j])
            }
        }
        return derTlv(0x06, baos.toByteArray())
    }
}
