package com.example.system

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.util.Base64
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher

internal object AdbProtocolClient {
    private const val ADB_CMD_CNXN = 0x4e584e43
    private const val ADB_CMD_AUTH = 0x48545541
    private const val ADB_CMD_OPEN = 0x4e45504f
    private const val ADB_CMD_OKAY = 0x59414b4f
    private const val ADB_CMD_WRTE = 0x45545257
    private const val ADB_CMD_CLSE = 0x45534c43
    private const val ADB_VERSION = 0x01000000
    private const val ADB_MAXDATA = 4096
    private const val ADB_AUTH_TOKEN = 1
    private const val ADB_AUTH_SIGNATURE = 2
    private const val ADB_AUTH_RSAPUBLICKEY = 3

    private class AdbPacket(
        val command: Int,
        val arg0: Int,
        val arg1: Int,
        val payload: ByteArray
    )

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

    fun probeLocalPort(port: Int, timeoutMs: Int = 550): Boolean {
        if (port !in 1024..65535) return false
        return runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress("127.0.0.1", port), timeoutMs)
                true
            }
        }.getOrDefault(false)
    }

    /**
     * Opens an ephemeral localhost ADB connection, sends CNXN + AUTH + OPEN("shell:..."),
     * and immediately closes the socket in a `use` block so zero threads or sockets remain alive.
     */
    fun executeEphemeralAdbSocketCommand(
        context: Context,
        port: Int,
        shellCommand: String
    ): Boolean {
        if (port !in 1024..65535) return false
        return runCatching {
            val keyPair = ensureAdbRsaKeyPair(context) ?: return false
            Socket().use { socket ->
                socket.soTimeout = 1400
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress("127.0.0.1", port), 750)
                val out = socket.getOutputStream()
                val input = socket.getInputStream()

                val banner = "host::features=shell_v2,cmd\u0000".toByteArray(StandardCharsets.UTF_8)
                writeAdbPacket(out, ADB_CMD_CNXN, ADB_VERSION, ADB_MAXDATA, banner)

                val firstMsg = readAdbPacket(input) ?: return false
                var connected = firstMsg.command == ADB_CMD_CNXN

                if (firstMsg.command == ADB_CMD_AUTH && firstMsg.arg0 == ADB_AUTH_TOKEN) {
                    val signature = signAdbToken(keyPair.private, firstMsg.payload)
                    writeAdbPacket(out, ADB_CMD_AUTH, ADB_AUTH_SIGNATURE, 0, signature)
                    val secondMsg = readAdbPacket(input)
                    if (secondMsg?.command == ADB_CMD_CNXN) {
                        connected = true
                    } else if (secondMsg?.command == ADB_CMD_AUTH) {
                        val pubKeyBytes = formatAdbPublicKeyPayload(keyPair.public)
                        writeAdbPacket(out, ADB_CMD_AUTH, ADB_AUTH_RSAPUBLICKEY, 0, pubKeyBytes)
                        val thirdMsg = readAdbPacket(input)
                        connected = thirdMsg?.command == ADB_CMD_CNXN
                    }
                }

                if (!connected) return false

                val openPayload = "shell:$shellCommand\u0000".toByteArray(StandardCharsets.UTF_8)
                val localId = 1
                writeAdbPacket(out, ADB_CMD_OPEN, localId, 0, openPayload)

                val openResp = readAdbPacket(input)
                val remoteId = openResp?.arg0 ?: 0
                if (openResp?.command == ADB_CMD_OKAY || openResp?.command == ADB_CMD_WRTE) {
                    writeAdbPacket(out, ADB_CMD_CLSE, localId, remoteId, ByteArray(0))
                }
                true
            }
        }.getOrDefault(false)
    }

    fun executeLocalShellBatch(commands: List<String>) {
        runCatching {
            val joined = commands.joinToString(" ; ")
            val process = ProcessBuilder("sh", "-c", joined)
                .redirectErrorStream(true)
                .start()
            process.waitFor(1200, TimeUnit.MILLISECONDS)
            if (process.isAlive) {
                process.destroy()
            }
        }
    }

    fun ensureAdbRsaKeyPair(context: Context): KeyPair? {
        return runCatching {
            val privFile = File(context.filesDir, "lun_adb_rsa.pk8")
            val pubFile = File(context.filesDir, "lun_adb_rsa.pub")
            if (privFile.exists() && pubFile.exists()) {
                val kf = KeyFactory.getInstance("RSA")
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privFile.readBytes()))
                val pub = kf.generatePublic(X509EncodedKeySpec(pubFile.readBytes()))
                KeyPair(pub, priv)
            } else {
                val kpg = KeyPairGenerator.getInstance("RSA")
                kpg.initialize(2048)
                val pair = kpg.generateKeyPair()
                privFile.writeBytes(pair.private.encoded)
                pubFile.writeBytes(pair.public.encoded)
                pair
            }
        }.getOrNull()
    }

    private fun writeAdbPacket(
        out: OutputStream,
        command: Int,
        arg0: Int,
        arg1: Int,
        payload: ByteArray
    ) {
        var checksum = 0
        for (b in payload) {
            checksum += (b.toInt() and 0xFF)
        }
        val header = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        header.putInt(command)
        header.putInt(arg0)
        header.putInt(arg1)
        header.putInt(payload.size)
        header.putInt(checksum)
        header.putInt(command xor -0x1)
        out.write(header.array())
        if (payload.isNotEmpty()) {
            out.write(payload)
        }
        out.flush()
    }

    private fun readAdbPacket(input: InputStream): AdbPacket? {
        val headerBytes = ByteArray(24)
        var readTotal = 0
        while (readTotal < 24) {
            val r = input.read(headerBytes, readTotal, 24 - readTotal)
            if (r < 0) return null
            readTotal += r
        }
        val header = ByteBuffer.wrap(headerBytes).order(ByteOrder.LITTLE_ENDIAN)
        val command = header.int
        val arg0 = header.int
        val arg1 = header.int
        val payloadLength = header.int.coerceIn(0, 65536)
        header.int // checksum
        header.int // magic

        val payload = ByteArray(payloadLength)
        var payloadRead = 0
        while (payloadRead < payloadLength) {
            val r = input.read(payload, payloadRead, payloadLength - payloadRead)
            if (r < 0) break
            payloadRead += r
        }
        return AdbPacket(command, arg0, arg1, payload)
    }

    private fun signAdbToken(privateKey: PrivateKey, token: ByteArray): ByteArray {
        return runCatching {
            val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
            cipher.init(Cipher.ENCRYPT_MODE, privateKey)
            cipher.doFinal(token)
        }.getOrElse {
            runCatching {
                val sig = Signature.getInstance("SHA1withRSA")
                sig.initSign(privateKey)
                sig.update(token)
                sig.sign()
            }.getOrDefault(ByteArray(0))
        }
    }

    private fun formatAdbPublicKeyPayload(publicKey: PublicKey): ByteArray {
        val b64 = Base64.encodeToString(publicKey.encoded, Base64.NO_WRAP)
        return "$b64 lunbooster@local\u0000".toByteArray(StandardCharsets.UTF_8)
    }
}
