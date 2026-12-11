package com.romankozak.forwardappmobile.core.sync

import java.net.Socket
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.X509Certificate
import javax.net.ssl.KeyManager
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedKeyManager

/** Each endpoint provisions a separate identity per pairing. The remote certificate is confirmed out of band. */
internal class WifiPairIdentity(val certificate: X509Certificate, private val key: PrivateKey) {
    fun confirm(remote: X509Certificate): WifiPairChannel {
        require(!remote.encoded.contentEquals(certificate.encoded))
        certificate.checkValidity()
        remote.checkValidity()
        val trust = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setCertificateEntry("peer", remote)
        }
        val managers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(trust) }
        val local = object : X509ExtendedKeyManager() {
            override fun getCertificateChain(alias: String?) = if (alias == "local") arrayOf(certificate) else null
            override fun getPrivateKey(alias: String?) = if (alias == "local") key else null
            override fun getClientAliases(type: String?, issuers: Array<out Principal>?) =
                if (type == key.algorithm) arrayOf("local") else null
            override fun getServerAliases(type: String?, issuers: Array<out Principal>?) = getClientAliases(type, issuers)
            override fun chooseClientAlias(types: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) =
                if (types?.contains(key.algorithm) == true) "local" else null
            override fun chooseServerAlias(type: String?, issuers: Array<out Principal>?, socket: Socket?) =
                getServerAliases(type, issuers)?.first()
            override fun chooseEngineClientAlias(types: Array<out String>?, issuers: Array<out Principal>?, engine: SSLEngine?) =
                chooseClientAlias(types, issuers, null)
            override fun chooseEngineServerAlias(type: String?, issuers: Array<out Principal>?, engine: SSLEngine?) =
                chooseServerAlias(type, issuers, null)
        }
        val tls = SSLContext.getInstance("TLS").apply { init(arrayOf<KeyManager>(local), managers.trustManagers, null) }
        val pins = listOf(certificate, remote).map { sha256Hex(it.encoded) }.sorted()
        return WifiPairChannel(tls, remote, sha256Hex(pins.joinToString(":").toByteArray(Charsets.US_ASCII)))
    }
}

internal fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

internal class WifiPairChannel internal constructor(
    private val tls: SSLContext,
    private val confirmedPeer: X509Certificate,
    val bindingId: String,
) {
    /** Owns the connected socket. No application data is exposed before mutual authentication. */
    suspend fun <T> use(raw: Socket, initiator: Boolean, block: suspend (SSLSocket) -> T): T = raw.use {
        (tls.socketFactory.createSocket(raw, raw.inetAddress.hostAddress, raw.port, true) as SSLSocket).use { socket ->
            socket.soTimeout = 15_000
            socket.useClientMode = initiator
            if (!initiator) socket.needClientAuth = true
            socket.enabledProtocols = socket.supportedProtocols.filter { it == "TLSv1.2" || it == "TLSv1.3" }.toTypedArray()
            socket.startHandshake()
            confirmedPeer.checkValidity()
            check(MessageDigest.isEqual(socket.session.peerCertificates.first().encoded, confirmedPeer.encoded)) {
                "Unconfirmed peer certificate"
            }
            block(socket)
        }
    }
}
