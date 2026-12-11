package com.romankozak.forwardappmobile.core.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.UUID

/** Local pairing credentials are independent of Room replacement and backup settings. */
internal class WifiPairCredentials(context: Context) {
    private val pins = context.getSharedPreferences("wifi_delivery_pair_certificates", Context.MODE_PRIVATE)
    private fun keys() = KeyStore.getInstance("AndroidKeyStore").also { it.load(null) }

    fun createIdentity(): String {
        val alias = "forwardapp.wifi.delivery.${UUID.randomUUID()}"
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply {
            initialize(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA384)
                .build())
        }.generateKeyPair()
        return alias
    }

    fun publicCertificate(alias: String): ByteArray = identity(alias).certificate.encoded

    private fun identity(alias: String): WifiPairIdentity {
        require(alias.startsWith("forwardapp.wifi.delivery."))
        val store = keys()
        return WifiPairIdentity(store.getCertificate(alias) as X509Certificate, store.getKey(alias, null) as PrivateKey)
    }

    private fun certificate(der: ByteArray): X509Certificate {
        require(der.size in 1..8192)
        return CertificateFactory.getInstance("X.509").generateCertificate(der.inputStream()) as X509Certificate
    }

    /** Call only after explicit confirmation of the other endpoint's public certificate. */
    fun confirm(alias: String, remoteDer: ByteArray): WifiPairChannel = synchronized(lock) {
        val cert = certificate(remoteDer)
        val channel = identity(alias).confirm(cert)
        val encoded = Base64.encodeToString(cert.encoded, Base64.NO_WRAP)
        val previous = pins.getString(alias, null)
        require(previous == null || previous == encoded) { "Replacement requires a new pairing" }
        check(pins.edit().putString(alias, encoded).commit())
        channel
    }

    /** A confirmed mapping with a missing key or malformed pin fails closed. */
    fun channel(alias: String): WifiPairChannel {
        val pin = requireNotNull(pins.getString(alias, null)) { "Pairing is not confirmed" }
        return identity(alias).confirm(certificate(Base64.decode(pin, Base64.NO_WRAP)))
    }

    private companion object { val lock = Any() }
}
