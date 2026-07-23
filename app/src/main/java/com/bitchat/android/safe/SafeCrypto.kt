package com.bitchat.android.safe

import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object SafeCrypto {
    private val random = SecureRandom()
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder = Base64.getUrlDecoder()

    fun b64(data: ByteArray): String = encoder.encodeToString(data)

    fun unb64(value: String): ByteArray = decoder.decode(value)

    fun randomBytes(size: Int): ByteArray = ByteArray(size).also(random::nextBytes)

    fun randomId(): String = b64(randomBytes(16))

    fun generateSigningKeyPair(): SafeKeyPair {
        val privateKey = Ed25519PrivateKeyParameters(random)
        return SafeKeyPair(
            privateKey = b64(privateKey.encoded),
            publicKey = b64(privateKey.generatePublicKey().encoded)
        )
    }

    fun generateAgreementKeyPair(): SafeKeyPair {
        val privateKey = X25519PrivateKeyParameters(random)
        return SafeKeyPair(
            privateKey = b64(privateKey.encoded),
            publicKey = b64(privateKey.generatePublicKey().encoded)
        )
    }

    fun sign(privateKey: String, data: ByteArray): String {
        val signer = Ed25519Signer()
        signer.init(true, Ed25519PrivateKeyParameters(unb64(privateKey), 0))
        signer.update(data, 0, data.size)
        return b64(signer.generateSignature())
    }

    fun verify(publicKey: String, data: ByteArray, signature: String): Boolean {
        return runCatching {
            val publicBytes = unb64(publicKey)
            val signatureBytes = unb64(signature)
            if (publicBytes.size != 32 || signatureBytes.size != 64) return false
            val verifier = Ed25519Signer()
            verifier.init(false, Ed25519PublicKeyParameters(publicBytes, 0))
            verifier.update(data, 0, data.size)
            verifier.verifySignature(signatureBytes)
        }.getOrDefault(false)
    }

    fun sharedSecret(privateKey: String, publicKey: String): ByteArray {
        val privateParams = X25519PrivateKeyParameters(unb64(privateKey), 0)
        val publicParams = X25519PublicKeyParameters(unb64(publicKey), 0)
        val output = ByteArray(32)
        privateParams.generateSecret(publicParams, output, 0)
        require(output.any { it != 0.toByte() }) { "Invalid X25519 shared secret" }
        return output
    }

    fun hkdfSha256(inputKeyMaterial: ByteArray, salt: ByteArray, info: ByteArray, size: Int = 32): ByteArray {
        require(size in 1..(255 * 32))
        val extract = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(if (salt.isEmpty()) ByteArray(32) else salt, "HmacSHA256"))
            doFinal(inputKeyMaterial)
        }
        val output = ByteArrayOutputStream()
        var previous = ByteArray(0)
        var counter = 1
        while (output.size() < size) {
            val block = Mac.getInstance("HmacSHA256").run {
                init(SecretKeySpec(extract, "HmacSHA256"))
                update(previous)
                update(info)
                update(counter.toByte())
                doFinal()
            }
            output.write(block)
            previous = block
            counter += 1
        }
        return output.toByteArray().copyOf(size)
    }

    fun encryptAesGcm(key: ByteArray, plaintext: ByteArray, aad: ByteArray): Pair<String, String> {
        require(key.size == 32)
        val nonce = randomBytes(12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        cipher.updateAAD(aad)
        return b64(nonce) to b64(cipher.doFinal(plaintext))
    }

    fun decryptAesGcm(key: ByteArray, nonce: String, ciphertext: String, aad: ByteArray): ByteArray {
        require(key.size == 32)
        val nonceBytes = unb64(nonce)
        require(nonceBytes.size == 12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonceBytes))
        cipher.updateAAD(aad)
        return cipher.doFinal(unb64(ciphertext))
    }

    fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)

    fun fingerprint(publicKey: String): String {
        val bytes = sha256(unb64(publicKey)).copyOf(10)
        return bytes.joinToString("") { "%02X".format(it) }
            .chunked(4)
            .joinToString(" ")
    }

    fun canonical(vararg fields: Any?): ByteArray {
        val output = ByteArrayOutputStream()
        DataOutputStream(output).use { stream ->
            stream.writeInt(fields.size)
            fields.forEach { field ->
                val bytes = when (field) {
                    null -> ByteArray(0)
                    is ByteArray -> field
                    else -> field.toString().toByteArray(Charsets.UTF_8)
                }
                stream.writeInt(bytes.size)
                stream.write(bytes)
            }
        }
        return output.toByteArray()
    }
}
