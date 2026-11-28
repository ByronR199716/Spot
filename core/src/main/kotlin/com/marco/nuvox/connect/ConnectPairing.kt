package com.marco.nuvox.connect

import java.net.InetAddress
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.Serializable
import okio.Buffer
import okio.ByteString
import okio.ByteString.Companion.decodeBase64

const val CONNECT_PAIRING_ATTRIBUTE = "pairing"
const val CONNECT_PAIRING_COMPARISON = "compare-1"
internal const val COMPARE_HELLO = "compare-1:"
internal const val PAIRING_FRAME_LIMIT = 2048

class ConnectEndpoint internal constructor(val address: InetAddress, val port: Int) {
    companion object {
        fun fromLan(address: InetAddress, port: Int): ConnectEndpoint? =
            if (address.isConnectLanAddress() && port in 1024..65535) ConnectEndpoint(address, port) else null

        fun parse(text: String): ConnectEndpoint? {
            val addressPort = text.trim()
            if (addressPort.length !in 9..21) return null
            val parts = addressPort.split(':')
            if (parts.size != 2 || !parts[1].all { it in '0'..'9' }) return null
            val octets = parts[0].split('.')
            if (octets.size != 4) return null
            val address = ByteArray(4)
            octets.forEachIndexed { index, octet ->
                if (octet.length !in 1..3 || !octet.all { it in '0'..'9' }) return null
                val value = octet.toInt()
                if (value > 255) return null
                address[index] = value.toByte()
            }
            return fromLan(InetAddress.getByAddress(address), parts[1].toIntOrNull() ?: return null)
        }
    }
}

@Serializable
internal data class ConnectPairingNonce(val nonce: String)

@Serializable
internal enum class ConnectPairingVote { WAITING, APPROVE, REJECT }

internal class ConnectPairingApproval {
    private val choice = AtomicReference(ConnectPairingVote.WAITING)
    private val completed = CompletableDeferred<ConnectPairingVote>()
    val vote: ConnectPairingVote get() = choice.get()

    fun answer(approve: Boolean) {
        val answer = if (approve) ConnectPairingVote.APPROVE else ConnectPairingVote.REJECT
        if (choice.compareAndSet(ConnectPairingVote.WAITING, answer)) completed.complete(answer)
    }

    suspend fun await(): Boolean = completed.await() == ConnectPairingVote.APPROVE
}

internal fun String.pairingSecret(): ByteString? =
    takeIf { length == 44 }?.decodeBase64()?.takeIf { it.size == 32 && it.base64Url() == this }

// The phone commits to its random value with the TLS certificate fingerprint before seeing the PC's value.
// This binds the displayed number to the TLS peer and prevents choosing both values after seeing the challenge.
internal fun connectPairingCommitment(pin: ByteString, phoneNonce: ByteString): ByteString =
    Buffer().writeUtf8("Nuvox Connect compare-1 commitment").write(pin).write(phoneNonce).readByteString().sha256()

internal fun connectPairingCode(pin: ByteString, phoneNonce: ByteString, desktopNonce: ByteString): String {
    val hash = Buffer().writeUtf8("Nuvox Connect compare-1 display")
        .write(pin).write(phoneNonce).write(desktopNonce).readByteString().sha256()
    val unsigned = ByteBuffer.wrap(hash.toByteArray()).int.toLong() and 0xffffffffL
    val numbers = (unsigned % 1_000_000).toString().padStart(6, '0')
    return numbers.take(3) + " " + numbers.takeLast(3)
}

internal fun ByteString.matchesPairingCommitment(pin: ByteString, phoneNonce: ByteString): Boolean =
    MessageDigest.isEqual(toByteArray(), connectPairingCommitment(pin, phoneNonce).toByteArray())
