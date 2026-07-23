package com.bitchat.android.safe

import com.google.gson.Gson

class SafeWireProtocol {
    companion object {
        const val PREFIX = "MESHAID1:"
        private const val VERSION = 1
        private const val KIND_PUBLIC = "PUBLIC"
        private const val KIND_DIRECT = "DIRECT"
        private const val KIND_CIRCLE = "CIRCLE"
        private const val KIND_MEMBER_ADD = "MEMBER_ADD"
        private const val KIND_CIRCLE_RESET = "CIRCLE_RESET"
        private const val MAX_WIRE_CHARS = 12_000
        private const val MAX_MESSAGE_BYTES = 1_000
        private const val MAX_AGE_MS = 72L * 60 * 60 * 1000
        private const val MAX_FUTURE_SKEW_MS = 10L * 60 * 1000
    }

    private val gson = Gson()

    private data class WireEnvelope(
        val v: Int,
        val kind: String,
        val id: String,
        val ts: Long,
        val senderName: String,
        val senderSigningKey: String,
        val circleId: String?,
        val epoch: Int?,
        val nonce: String?,
        val body: String,
        val signature: String
    )

    sealed class Decoded {
        data class Message(val value: SafeMessage) : Decoded()
        data class MemberAdded(val circleId: String, val member: CircleMember) : Decoded()
        data class CircleReset(val id: String, val circleId: String, val newEpoch: Int) : Decoded()
    }

    data class EncodedMessage(val wire: String, val message: SafeMessage)

    fun encodePublic(
        identity: SafeKeyPair,
        nickname: String,
        content: String,
        now: Long = System.currentTimeMillis()
    ): EncodedMessage {
        val cleanName = requireValidName(nickname)
        val cleanContent = requireValidContent(SafePublicPolicy.requireValidContent(content))
        val body = SafeCrypto.b64(cleanContent.toByteArray(Charsets.UTF_8))
        val unsigned = WireEnvelope(
            v = VERSION,
            kind = KIND_PUBLIC,
            id = SafeCrypto.randomId(),
            ts = now,
            senderName = cleanName,
            senderSigningKey = identity.publicKey,
            circleId = null,
            epoch = null,
            nonce = null,
            body = body,
            signature = ""
        )
        val envelope = unsigned.copy(signature = SafeCrypto.sign(identity.privateKey, signatureBytes(unsigned)))
        return EncodedMessage(
            wire = encode(envelope),
            message = envelope.toMessage(cleanContent, SafeMessageScope.PUBLIC, null, isMine = true)
        )
    }

    fun encodeCircleMessage(
        circle: StoredCircle,
        nickname: String,
        content: String,
        now: Long = System.currentTimeMillis()
    ): EncodedMessage {
        // The transport envelope deliberately omits the circle nickname. Receivers resolve
        // it from the QR-approved membership record after signature verification.
        requireValidName(nickname)
        val cleanContent = requireValidContent(content)
        require(circle.members.any { it.signingPublicKey == circle.localSigningPublicKey }) {
            "Local key is not a member of this circle"
        }
        val base = WireEnvelope(
            v = VERSION,
            kind = KIND_CIRCLE,
            id = SafeCrypto.randomId(),
            ts = now,
            senderName = "",
            senderSigningKey = circle.localSigningPublicKey,
            circleId = circle.id,
            epoch = circle.epoch,
            nonce = null,
            body = "",
            signature = ""
        )
        val (nonce, ciphertext) = SafeCrypto.encryptAesGcm(
            key = SafeCrypto.unb64(circle.groupKey),
            plaintext = cleanContent.toByteArray(Charsets.UTF_8),
            aad = encryptionAad(base)
        )
        val unsigned = base.copy(nonce = nonce, body = ciphertext)
        val envelope = unsigned.copy(
            signature = SafeCrypto.sign(circle.localSigningPrivateKey, signatureBytes(unsigned))
        )
        return EncodedMessage(
            wire = encode(envelope),
            message = envelope.toMessage(
                cleanContent,
                SafeMessageScope.TRUSTED_CIRCLE,
                circle.id,
                isMine = true,
                resolvedSenderName = circle.members.first { it.signingPublicKey == circle.localSigningPublicKey }.name
            )
        )
    }

    /**
     * Creates a signed inner message for an already encrypted, peer-addressed Noise session.
     * The signed recipient ID prevents the inner payload from being replayed to another peer.
     * `circleId` is reused as the v1 addressed-ID field to preserve the canonical v1 envelope.
     */
    fun encodeDirect(
        identity: SafeKeyPair,
        nickname: String,
        content: String,
        recipientPeerId: String,
        now: Long = System.currentTimeMillis()
    ): EncodedMessage {
        val cleanName = requireValidName(nickname)
        val cleanContent = requireValidContent(content)
        val cleanRecipient = requireValidPeerId(recipientPeerId)
        val unsigned = WireEnvelope(
            v = VERSION,
            kind = KIND_DIRECT,
            id = SafeCrypto.randomId(),
            ts = now,
            senderName = cleanName,
            senderSigningKey = identity.publicKey,
            circleId = cleanRecipient,
            epoch = null,
            nonce = null,
            body = SafeCrypto.b64(cleanContent.toByteArray(Charsets.UTF_8)),
            signature = ""
        )
        val envelope = unsigned.copy(signature = SafeCrypto.sign(identity.privateKey, signatureBytes(unsigned)))
        return EncodedMessage(
            wire = encode(envelope),
            message = envelope.toMessage(cleanContent, SafeMessageScope.DIRECT, null, isMine = true)
        )
    }

    fun encodeMemberAdded(
        circle: StoredCircle,
        member: CircleMember,
        adminName: String,
        now: Long = System.currentTimeMillis()
    ): String {
        require(circle.isLocalAdmin) { "Only the circle admin can add members" }
        require(member.role == CircleRole.MEMBER) { "An invitation cannot create another admin" }
        requireValidName(adminName)
        val memberJson = gson.toJson(member)
        val base = WireEnvelope(
            v = VERSION,
            kind = KIND_MEMBER_ADD,
            id = SafeCrypto.randomId(),
            ts = now,
            senderName = "",
            senderSigningKey = circle.localSigningPublicKey,
            circleId = circle.id,
            epoch = circle.epoch,
            nonce = null,
            body = "",
            signature = ""
        )
        val (nonce, ciphertext) = SafeCrypto.encryptAesGcm(
            key = SafeCrypto.unb64(circle.groupKey),
            plaintext = memberJson.toByteArray(Charsets.UTF_8),
            aad = encryptionAad(base)
        )
        val unsigned = base.copy(nonce = nonce, body = ciphertext)
        return encode(unsigned.copy(
            signature = SafeCrypto.sign(circle.localSigningPrivateKey, signatureBytes(unsigned))
        ))
    }

    /**
     * Public, admin-signed epoch announcement. It contains no group key or removed-member identity;
     * old members use it only to delete an obsolete local key and show that re-admission is needed.
     */
    fun encodeCircleReset(
        circle: StoredCircle,
        now: Long = System.currentTimeMillis()
    ): String {
        require(circle.isLocalAdmin) { "Only the circle admin can announce an epoch reset" }
        require(circle.epoch > 1) { "Circle reset must advance the epoch" }
        val unsigned = WireEnvelope(
            v = VERSION,
            kind = KIND_CIRCLE_RESET,
            id = SafeCrypto.randomId(),
            ts = now,
            senderName = "",
            senderSigningKey = circle.localSigningPublicKey,
            circleId = circle.id,
            epoch = circle.epoch,
            nonce = null,
            body = "",
            signature = ""
        )
        return encode(unsigned.copy(
            signature = SafeCrypto.sign(circle.localSigningPrivateKey, signatureBytes(unsigned))
        ))
    }

    fun decode(
        wire: String,
        circles: Map<String, StoredCircle>,
        localPublicSessionKey: String,
        now: Long = System.currentTimeMillis(),
        localPeerId: String = "",
        revokedCircles: Map<String, RevokedCircleNotice> = emptyMap()
    ): Decoded? {
        if (!wire.startsWith(PREFIX) || wire.length > MAX_WIRE_CHARS) return null
        return runCatching {
            val json = String(SafeCrypto.unb64(wire.removePrefix(PREFIX)), Charsets.UTF_8)
            val envelope = gson.fromJson(json, WireEnvelope::class.java) ?: return null
            if (!isValidEnvelope(envelope, now)) return null
            if (!SafeCrypto.verify(envelope.senderSigningKey, signatureBytes(envelope), envelope.signature)) return null

            when (envelope.kind) {
                KIND_PUBLIC -> {
                    if (envelope.circleId != null || envelope.epoch != null || envelope.nonce != null) return null
                    val content = SafePublicPolicy.requireValidContent(decodeContent(envelope.body))
                    Decoded.Message(
                        envelope.toMessage(
                            content = content,
                            scope = SafeMessageScope.PUBLIC,
                            circleId = null,
                            isMine = envelope.senderSigningKey == localPublicSessionKey
                        )
                    )
                }

                KIND_DIRECT -> {
                    if (envelope.epoch != null || envelope.nonce != null) return null
                    val recipientPeerId = envelope.circleId ?: return null
                    if (!isValidPeerId(recipientPeerId)) return null
                    if (!recipientPeerId.equals(localPeerId, ignoreCase = true)) return null
                    val content = decodeContent(envelope.body)
                    Decoded.Message(
                        envelope.toMessage(
                            content = content,
                            scope = SafeMessageScope.DIRECT,
                            circleId = null,
                            isMine = envelope.senderSigningKey == localPublicSessionKey
                        )
                    )
                }

                KIND_CIRCLE -> {
                    val circle = circles[envelope.circleId] ?: return null
                    if (!isValidCircleEnvelope(envelope, circle)) return null
                    val content = decryptContent(envelope, circle)
                    Decoded.Message(
                        envelope.toMessage(
                            content = content,
                            scope = SafeMessageScope.TRUSTED_CIRCLE,
                            circleId = circle.id,
                            isMine = envelope.senderSigningKey == circle.localSigningPublicKey,
                            resolvedSenderName = circle.members.first {
                                it.signingPublicKey == envelope.senderSigningKey
                            }.name
                        )
                    )
                }

                KIND_MEMBER_ADD -> {
                    val circle = circles[envelope.circleId] ?: return null
                    if (!isValidCircleEnvelope(envelope, circle)) return null
                    if (envelope.senderSigningKey != circle.adminSigningPublicKey) return null
                    val plaintext = decryptContent(envelope, circle)
                    val member = gson.fromJson(plaintext, CircleMember::class.java) ?: return null
                    if (member.role != CircleRole.MEMBER || !isValidName(member.name)) return null
                    if (SafeCrypto.unb64(member.signingPublicKey).size != 32) return null
                    Decoded.MemberAdded(circle.id, member)
                }

                KIND_CIRCLE_RESET -> {
                    val circleId = envelope.circleId ?: return null
                    val circle = circles[circleId]
                    val revoked = revokedCircles[circleId]
                    val expectedAdminKey = circle?.adminSigningPublicKey
                        ?: revoked?.adminSigningPublicKey
                        ?: return null
                    val newEpoch = envelope.epoch ?: return null
                    val knownEpoch = maxOf(circle?.epoch ?: 0, revoked?.requiredEpoch ?: 0)
                    if (envelope.senderSigningKey != expectedAdminKey) return null
                    if (newEpoch <= knownEpoch || envelope.nonce != null || envelope.body.isNotEmpty()) return null
                    Decoded.CircleReset(envelope.id, circleId, newEpoch)
                }

                else -> null
            }
        }.getOrNull()
    }

    private fun encode(envelope: WireEnvelope): String {
        val value = PREFIX + SafeCrypto.b64(gson.toJson(envelope).toByteArray(Charsets.UTF_8))
        require(value.length <= MAX_WIRE_CHARS) { "Encoded message is too large" }
        return value
    }

    private fun isValidEnvelope(envelope: WireEnvelope, now: Long): Boolean {
        if (envelope.v != VERSION) return false
        if (envelope.id.length !in 16..40) return false
        val namedMessage = envelope.kind == KIND_PUBLIC || envelope.kind == KIND_DIRECT
        if (namedMessage && !isValidName(envelope.senderName)) return false
        if (!namedMessage && envelope.senderName.isNotEmpty()) return false
        if (envelope.ts < now - MAX_AGE_MS || envelope.ts > now + MAX_FUTURE_SKEW_MS) return false
        if (envelope.body.length > MAX_WIRE_CHARS || envelope.signature.length > 128) return false
        return runCatching { SafeCrypto.unb64(envelope.senderSigningKey).size == 32 }.getOrDefault(false)
    }

    private fun isValidCircleEnvelope(envelope: WireEnvelope, circle: StoredCircle): Boolean {
        if (envelope.circleId != circle.id || envelope.epoch != circle.epoch) return false
        if (envelope.nonce.isNullOrBlank()) return false
        return circle.members.any { it.signingPublicKey == envelope.senderSigningKey }
    }

    private fun decryptContent(envelope: WireEnvelope, circle: StoredCircle): String {
        val plaintext = SafeCrypto.decryptAesGcm(
            key = SafeCrypto.unb64(circle.groupKey),
            nonce = requireNotNull(envelope.nonce),
            ciphertext = envelope.body,
            aad = encryptionAad(envelope)
        )
        val content = String(plaintext, Charsets.UTF_8)
        return requireValidContent(content)
    }

    private fun decodeContent(body: String): String {
        val content = String(SafeCrypto.unb64(body), Charsets.UTF_8)
        return requireValidContent(content)
    }

    private fun encryptionAad(envelope: WireEnvelope): ByteArray = SafeCrypto.canonical(
        envelope.v,
        envelope.kind,
        envelope.id,
        envelope.ts,
        envelope.senderName,
        envelope.senderSigningKey,
        envelope.circleId,
        envelope.epoch
    )

    private fun signatureBytes(envelope: WireEnvelope): ByteArray = SafeCrypto.canonical(
        encryptionAad(envelope),
        envelope.nonce,
        envelope.body
    )

    private fun WireEnvelope.toMessage(
        content: String,
        scope: SafeMessageScope,
        circleId: String?,
        isMine: Boolean,
        resolvedSenderName: String = senderName
    ): SafeMessage = SafeMessage(
        id = id,
        senderName = resolvedSenderName,
        senderFingerprint = SafeCrypto.fingerprint(senderSigningKey),
        content = content,
        timestamp = ts,
        scope = scope,
        circleId = circleId,
        isMine = isMine
    )

    private fun requireValidName(value: String): String {
        val clean = value.trim().replace(Regex("[\\p{Cntrl}\\r\\n\\t]"), "")
        require(isValidName(clean)) { "Name must be 1-24 visible characters" }
        return clean
    }

    private fun isValidName(value: String): Boolean =
        value.isNotBlank() && value.length <= 24 && value.none { it.isISOControl() }

    private fun requireValidContent(value: String): String {
        val clean = value.trim()
        require(clean.isNotEmpty()) { "Message cannot be empty" }
        require(clean.toByteArray(Charsets.UTF_8).size <= MAX_MESSAGE_BYTES) { "Message is too long" }
        return clean
    }

    private fun requireValidPeerId(value: String): String {
        val clean = value.trim().lowercase()
        require(isValidPeerId(clean)) { "Recipient is not a valid mesh peer" }
        return clean
    }

    private fun isValidPeerId(value: String): Boolean =
        value.length == 16 && value.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
}
