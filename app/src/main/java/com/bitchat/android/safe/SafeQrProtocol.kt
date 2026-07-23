package com.bitchat.android.safe

import com.google.gson.Gson

class SafeQrProtocol {
    companion object {
        const val PREFIX = "MESHAIDQR2:"
        private const val VERSION = 2
        private const val OFFER = "OFFER"
        private const val REQUEST = "REQUEST"
        private const val WELCOME = "WELCOME"
        private const val INVITE_LIFETIME_MS = 5L * 60 * 1000
        private const val MAX_QR_CHARS = 8_000
        private const val MAX_MEMBERS = 50
        private val WELCOME_INFO = "MeshAid circle welcome v1".toByteArray(Charsets.UTF_8)
    }

    enum class Kind { OFFER, REQUEST, WELCOME }

    data class OfferResult(val code: String, val pendingInvite: PendingInvite)
    data class JoinResult(
        val code: String,
        val pendingJoin: PendingJoin,
        val circleName: String,
        val circleEpoch: Int,
        val adminSigningPublicKey: String,
        val adminFingerprint: String
    )
    data class ApprovalResult(
        val updatedCircle: StoredCircle,
        val member: CircleMember,
        val welcomeCode: String
    )

    private data class QrHeader(val v: Int, val kind: String)

    private data class InviteOffer(
        val v: Int,
        val kind: String,
        val circleId: String,
        val circleName: String,
        val circleEpoch: Int,
        val inviteId: String,
        val expiresAt: Long,
        val adminName: String,
        val adminSigningKey: String,
        val adminAgreementKey: String,
        val signature: String
    )

    private data class JoinRequest(
        val v: Int,
        val kind: String,
        val circleId: String,
        val circleEpoch: Int,
        val inviteId: String,
        val offerHash: String,
        val expiresAt: Long,
        val joinerName: String,
        val joinerSigningKey: String,
        val joinerAgreementKey: String,
        val signature: String
    )

    private data class WelcomePacket(
        val v: Int,
        val kind: String,
        val circleId: String,
        val circleEpoch: Int,
        val inviteId: String,
        val offerHash: String,
        val expiresAt: Long,
        val adminSigningKey: String,
        val adminAgreementKey: String,
        val joinerSigningKey: String,
        val joinerAgreementKey: String,
        val nonce: String,
        val ciphertext: String,
        val signature: String
    )

    private data class WelcomePayload(
        val circleId: String,
        val circleName: String,
        val epoch: Int,
        val groupKey: String,
        val adminSigningPublicKey: String,
        val members: List<CircleMember>,
        val createdAt: Long
    )

    private val gson = Gson()

    fun createCircle(name: String, adminName: String, now: Long = System.currentTimeMillis()): StoredCircle {
        val cleanCircleName = requireCircleName(name)
        val cleanAdminName = requirePersonName(adminName)
        val signing = SafeCrypto.generateSigningKeyPair()
        val agreement = SafeCrypto.generateAgreementKeyPair()
        val admin = CircleMember(
            name = cleanAdminName,
            signingPublicKey = signing.publicKey,
            role = CircleRole.ADMIN,
            joinedAt = now
        )
        return StoredCircle(
            id = SafeCrypto.randomId(),
            name = cleanCircleName,
            epoch = 1,
            groupKey = SafeCrypto.b64(SafeCrypto.randomBytes(32)),
            adminSigningPublicKey = signing.publicKey,
            localSigningPrivateKey = signing.privateKey,
            localSigningPublicKey = signing.publicKey,
            localAgreementPrivateKey = agreement.privateKey,
            localAgreementPublicKey = agreement.publicKey,
            members = listOf(admin),
            createdAt = now
        )
    }

    fun createOffer(
        circle: StoredCircle,
        adminName: String,
        now: Long = System.currentTimeMillis()
    ): OfferResult {
        require(circle.isLocalAdmin) { "Only the circle admin can create invitations" }
        val unsigned = InviteOffer(
            v = VERSION,
            kind = OFFER,
            circleId = circle.id,
            circleName = requireCircleName(circle.name),
            circleEpoch = circle.epoch,
            inviteId = SafeCrypto.randomId(),
            expiresAt = now + INVITE_LIFETIME_MS,
            adminName = requirePersonName(adminName),
            adminSigningKey = circle.localSigningPublicKey,
            adminAgreementKey = circle.localAgreementPublicKey,
            signature = ""
        )
        val offer = unsigned.copy(
            signature = SafeCrypto.sign(circle.localSigningPrivateKey, offerCanonical(unsigned))
        )
        val code = encode(offer)
        return OfferResult(
            code = code,
            pendingInvite = PendingInvite(
                inviteId = offer.inviteId,
                circleId = circle.id,
                circleEpoch = circle.epoch,
                offerHash = hashCode(code),
                expiresAt = offer.expiresAt
            )
        )
    }

    /**
     * Revocation for the current MVP: rotate the group key and retain only the admin.
     * Other trusted members must be re-admitted so no removed device keeps the new key.
     */
    fun revokeMemberAndReset(circle: StoredCircle, memberSigningKey: String): StoredCircle {
        require(circle.isLocalAdmin) { "Only the circle admin can revoke members" }
        val target = circle.members.firstOrNull { it.signingPublicKey == memberSigningKey }
            ?: error("Member not found")
        require(target.role == CircleRole.MEMBER) { "The circle admin cannot be removed" }
        require(circle.epoch < Int.MAX_VALUE) { "Circle epoch limit reached" }
        val admin = circle.members.firstOrNull {
            it.role == CircleRole.ADMIN && it.signingPublicKey == circle.adminSigningPublicKey
        } ?: error("Circle admin record is missing")
        return circle.copy(
            epoch = circle.epoch + 1,
            groupKey = SafeCrypto.b64(SafeCrypto.randomBytes(32)),
            members = listOf(admin)
        )
    }

    fun acceptOffer(
        code: String,
        joinerName: String,
        now: Long = System.currentTimeMillis()
    ): JoinResult {
        val offer = parseOffer(code)
        validateOffer(offer, now)
        val signing = SafeCrypto.generateSigningKeyPair()
        val agreement = SafeCrypto.generateAgreementKeyPair()
        val offerHash = hashCode(code)
        val cleanJoinerName = requirePersonName(joinerName)
        val unsigned = JoinRequest(
            v = VERSION,
            kind = REQUEST,
            circleId = offer.circleId,
            circleEpoch = offer.circleEpoch,
            inviteId = offer.inviteId,
            offerHash = offerHash,
            expiresAt = offer.expiresAt,
            joinerName = cleanJoinerName,
            joinerSigningKey = signing.publicKey,
            joinerAgreementKey = agreement.publicKey,
            signature = ""
        )
        val request = unsigned.copy(
            signature = SafeCrypto.sign(signing.privateKey, requestCanonical(unsigned))
        )
        return JoinResult(
            code = encode(request),
            pendingJoin = PendingJoin(
                inviteId = offer.inviteId,
                circleId = offer.circleId,
                circleEpoch = offer.circleEpoch,
                offerHash = offerHash,
                offerCode = code,
                expiresAt = offer.expiresAt,
                localName = cleanJoinerName,
                signingPrivateKey = signing.privateKey,
                signingPublicKey = signing.publicKey,
                agreementPrivateKey = agreement.privateKey,
                agreementPublicKey = agreement.publicKey
            ),
            circleName = offer.circleName,
            circleEpoch = offer.circleEpoch,
            adminSigningPublicKey = offer.adminSigningKey,
            adminFingerprint = SafeCrypto.fingerprint(offer.adminSigningKey)
        )
    }

    /** Recreates the exact signed request for an already-pending offer without minting a second identity. */
    fun resumePendingJoin(
        pending: PendingJoin,
        now: Long = System.currentTimeMillis()
    ): JoinResult {
        val offer = parseOffer(pending.offerCode)
        validateOffer(offer, now)
        require(
            pending.circleId == offer.circleId &&
                pending.circleEpoch == offer.circleEpoch &&
                pending.inviteId == offer.inviteId &&
                pending.offerHash == hashCode(pending.offerCode) &&
                pending.expiresAt == offer.expiresAt
        ) { "Saved join request does not match this invitation" }
        val unsigned = JoinRequest(
            v = VERSION,
            kind = REQUEST,
            circleId = pending.circleId,
            circleEpoch = pending.circleEpoch,
            inviteId = pending.inviteId,
            offerHash = pending.offerHash,
            expiresAt = pending.expiresAt,
            joinerName = requirePersonName(pending.localName),
            joinerSigningKey = pending.signingPublicKey,
            joinerAgreementKey = pending.agreementPublicKey,
            signature = ""
        )
        val request = unsigned.copy(
            signature = SafeCrypto.sign(pending.signingPrivateKey, requestCanonical(unsigned))
        )
        return JoinResult(
            code = encode(request),
            pendingJoin = pending,
            circleName = offer.circleName,
            circleEpoch = offer.circleEpoch,
            adminSigningPublicKey = offer.adminSigningKey,
            adminFingerprint = SafeCrypto.fingerprint(offer.adminSigningKey)
        )
    }

    fun inspectRequest(
        code: String,
        pendingInvites: List<PendingInvite>,
        circles: List<StoredCircle>,
        now: Long = System.currentTimeMillis()
    ): JoinCandidate {
        val request = parseRequest(code)
        validateRequest(request, now)
        val pending = pendingInvites.firstOrNull { it.inviteId == request.inviteId }
            ?: error("This invite was not created on this device")
        require(!pending.consumed) { "This invitation has already been used" }
        require(
            pending.expiresAt >= now && pending.offerHash == request.offerHash &&
                pending.circleEpoch == request.circleEpoch
        ) { "Invitation mismatch or expired" }
        val circle = circles.firstOrNull { it.id == request.circleId }
            ?: error("Circle not found")
        require(
            circle.isLocalAdmin && pending.circleId == circle.id && circle.epoch == request.circleEpoch
        ) { "Only the circle admin for this epoch can approve this request" }
        require(circle.members.none { it.signingPublicKey == request.joinerSigningKey }) { "This device is already a member" }
        require(circle.members.size < MAX_MEMBERS) { "Circle member limit reached" }
        return JoinCandidate(
            name = request.joinerName,
            fingerprint = SafeCrypto.fingerprint(request.joinerSigningKey),
            requestCode = code,
            inviteId = request.inviteId,
            circleId = request.circleId,
            existingNameMatch = circle.members.any {
                it.name.equals(request.joinerName, ignoreCase = true)
            }
        )
    }

    fun approveRequest(
        candidate: JoinCandidate,
        pendingInvite: PendingInvite,
        circle: StoredCircle,
        now: Long = System.currentTimeMillis()
    ): ApprovalResult {
        val request = parseRequest(candidate.requestCode)
        validateRequest(request, now)
        require(
            circle.isLocalAdmin && circle.id == request.circleId && circle.epoch == request.circleEpoch
        ) { "Circle admin or epoch mismatch" }
        require(!pendingInvite.consumed) { "This invitation has already been used" }
        require(
            pendingInvite.inviteId == request.inviteId &&
                pendingInvite.offerHash == request.offerHash &&
                pendingInvite.circleEpoch == request.circleEpoch
        ) {
            "Invitation mismatch"
        }
        require(pendingInvite.expiresAt >= now && request.expiresAt >= now) { "Invitation has expired" }
        require(circle.members.none { it.signingPublicKey == request.joinerSigningKey }) {
            "This device is already a member"
        }
        require(circle.members.size < MAX_MEMBERS) { "Circle member limit reached" }
        val member = CircleMember(
            name = requirePersonName(request.joinerName),
            signingPublicKey = request.joinerSigningKey,
            role = CircleRole.MEMBER,
            joinedAt = now
        )
        val updatedCircle = circle.copy(members = circle.members + member)
        require(updatedCircle.members.size <= MAX_MEMBERS)

        val payload = WelcomePayload(
            circleId = circle.id,
            circleName = circle.name,
            epoch = circle.epoch,
            groupKey = circle.groupKey,
            adminSigningPublicKey = circle.adminSigningPublicKey,
            members = updatedCircle.members,
            createdAt = circle.createdAt
        )
        val base = WelcomePacket(
            v = VERSION,
            kind = WELCOME,
            circleId = circle.id,
            circleEpoch = circle.epoch,
            inviteId = request.inviteId,
            offerHash = request.offerHash,
            expiresAt = request.expiresAt,
            adminSigningKey = circle.localSigningPublicKey,
            adminAgreementKey = circle.localAgreementPublicKey,
            joinerSigningKey = request.joinerSigningKey,
            joinerAgreementKey = request.joinerAgreementKey,
            nonce = "",
            ciphertext = "",
            signature = ""
        )
        val shared = SafeCrypto.sharedSecret(circle.localAgreementPrivateKey, request.joinerAgreementKey)
        val welcomeKey = SafeCrypto.hkdfSha256(
            inputKeyMaterial = shared,
            salt = SafeCrypto.unb64(request.inviteId),
            info = WELCOME_INFO
        )
        val (nonce, ciphertext) = SafeCrypto.encryptAesGcm(
            key = welcomeKey,
            plaintext = gson.toJson(payload).toByteArray(Charsets.UTF_8),
            aad = welcomeAad(base)
        )
        val unsigned = base.copy(nonce = nonce, ciphertext = ciphertext)
        val welcome = unsigned.copy(
            signature = SafeCrypto.sign(circle.localSigningPrivateKey, welcomeSignatureBytes(unsigned))
        )
        return ApprovalResult(updatedCircle, member, encode(welcome))
    }

    fun consumeWelcome(
        code: String,
        pendingJoins: List<PendingJoin>,
        now: Long = System.currentTimeMillis()
    ): Pair<StoredCircle, String> {
        val welcome = parseWelcome(code)
        require(welcome.v == VERSION && welcome.kind == WELCOME) { "Unsupported welcome code" }
        require(welcome.circleEpoch > 0) { "Welcome has an invalid circle epoch" }
        require(welcome.expiresAt >= now) { "This welcome code has expired" }
        val pending = pendingJoins.firstOrNull { it.inviteId == welcome.inviteId }
            ?: error("No matching join request exists on this device")
        require(
            pending.circleId == welcome.circleId &&
                pending.circleEpoch == welcome.circleEpoch &&
                pending.offerHash == welcome.offerHash &&
                pending.signingPublicKey == welcome.joinerSigningKey &&
                pending.agreementPublicKey == welcome.joinerAgreementKey
        ) { "Welcome code is for a different device or invitation" }

        val offer = parseOffer(pending.offerCode)
        require(
            offer.circleEpoch == welcome.circleEpoch &&
                offer.adminSigningKey == welcome.adminSigningKey &&
                offer.adminAgreementKey == welcome.adminAgreementKey
        ) { "Organizer key changed during admission" }
        require(SafeCrypto.verify(
            welcome.adminSigningKey,
            welcomeSignatureBytes(welcome),
            welcome.signature
        )) { "Invalid organizer signature" }

        val shared = SafeCrypto.sharedSecret(pending.agreementPrivateKey, welcome.adminAgreementKey)
        val welcomeKey = SafeCrypto.hkdfSha256(
            inputKeyMaterial = shared,
            salt = SafeCrypto.unb64(welcome.inviteId),
            info = WELCOME_INFO
        )
        val plaintext = SafeCrypto.decryptAesGcm(
            key = welcomeKey,
            nonce = welcome.nonce,
            ciphertext = welcome.ciphertext,
            aad = welcomeAad(welcome)
        )
        val payload = gson.fromJson(String(plaintext, Charsets.UTF_8), WelcomePayload::class.java)
            ?: error("Invalid welcome payload")
        require(
            payload.circleId == welcome.circleId &&
                payload.epoch == welcome.circleEpoch &&
                payload.adminSigningPublicKey == welcome.adminSigningKey &&
                payload.groupKey.let { SafeCrypto.unb64(it).size == 32 } &&
                payload.members.size in 2..MAX_MEMBERS
        ) { "Invalid circle data" }
        require(payload.members.any {
            it.signingPublicKey == pending.signingPublicKey && it.role == CircleRole.MEMBER
        }) { "Welcome payload does not include this device" }
        require(payload.members.any {
            it.signingPublicKey == welcome.adminSigningKey && it.role == CircleRole.ADMIN
        }) { "Welcome payload does not include the organizer" }

        val circle = StoredCircle(
            id = payload.circleId,
            name = requireCircleName(payload.circleName),
            epoch = payload.epoch,
            groupKey = payload.groupKey,
            adminSigningPublicKey = payload.adminSigningPublicKey,
            localSigningPrivateKey = pending.signingPrivateKey,
            localSigningPublicKey = pending.signingPublicKey,
            localAgreementPrivateKey = pending.agreementPrivateKey,
            localAgreementPublicKey = pending.agreementPublicKey,
            members = payload.members,
            createdAt = payload.createdAt
        )
        return circle to pending.inviteId
    }

    fun kindOf(code: String): Kind? {
        if (!code.startsWith(PREFIX) || code.length > MAX_QR_CHARS) return null
        return runCatching {
            val json = decodeJson(code)
            val header = gson.fromJson(json, QrHeader::class.java)
            if (header.v != VERSION) return null
            when (header.kind) {
                OFFER -> Kind.OFFER
                REQUEST -> Kind.REQUEST
                WELCOME -> Kind.WELCOME
                else -> null
            }
        }.getOrNull()
    }

    private fun validateOffer(offer: InviteOffer, now: Long) {
        require(offer.v == VERSION && offer.kind == OFFER)
        require(offer.circleEpoch > 0) { "Invitation has an invalid circle epoch" }
        require(offer.expiresAt in now..(now + INVITE_LIFETIME_MS + 60_000)) { "Invitation is expired or has an invalid clock" }
        requireCircleName(offer.circleName)
        requirePersonName(offer.adminName)
        requireKey(offer.adminSigningKey)
        requireKey(offer.adminAgreementKey)
        require(SafeCrypto.verify(offer.adminSigningKey, offerCanonical(offer), offer.signature)) {
            "Invalid invitation signature"
        }
    }

    private fun validateRequest(request: JoinRequest, now: Long) {
        require(request.v == VERSION && request.kind == REQUEST)
        require(request.circleEpoch > 0) { "Join request has an invalid circle epoch" }
        require(request.expiresAt >= now) { "Join request has expired" }
        requirePersonName(request.joinerName)
        requireKey(request.joinerSigningKey)
        requireKey(request.joinerAgreementKey)
        require(SafeCrypto.verify(request.joinerSigningKey, requestCanonical(request), request.signature)) {
            "Invalid join request signature"
        }
    }

    private fun offerCanonical(value: InviteOffer): ByteArray = SafeCrypto.canonical(
        value.v, value.kind, value.circleId, value.circleName, value.circleEpoch, value.inviteId,
        value.expiresAt, value.adminName, value.adminSigningKey, value.adminAgreementKey
    )

    private fun requestCanonical(value: JoinRequest): ByteArray = SafeCrypto.canonical(
        value.v, value.kind, value.circleId, value.circleEpoch, value.inviteId, value.offerHash,
        value.expiresAt, value.joinerName, value.joinerSigningKey, value.joinerAgreementKey
    )

    private fun welcomeAad(value: WelcomePacket): ByteArray = SafeCrypto.canonical(
        value.v, value.kind, value.circleId, value.circleEpoch, value.inviteId, value.offerHash,
        value.expiresAt, value.adminSigningKey, value.adminAgreementKey,
        value.joinerSigningKey, value.joinerAgreementKey
    )

    private fun welcomeSignatureBytes(value: WelcomePacket): ByteArray = SafeCrypto.canonical(
        welcomeAad(value), value.nonce, value.ciphertext
    )

    private fun parseOffer(code: String): InviteOffer =
        gson.fromJson(decodeJson(code), InviteOffer::class.java) ?: error("Invalid invitation")

    private fun parseRequest(code: String): JoinRequest =
        gson.fromJson(decodeJson(code), JoinRequest::class.java) ?: error("Invalid join request")

    private fun parseWelcome(code: String): WelcomePacket =
        gson.fromJson(decodeJson(code), WelcomePacket::class.java) ?: error("Invalid welcome code")

    private fun decodeJson(code: String): String {
        require(code.startsWith(PREFIX) && code.length <= MAX_QR_CHARS) { "Not a MeshAid QR code" }
        return String(SafeCrypto.unb64(code.removePrefix(PREFIX)), Charsets.UTF_8)
    }

    private fun encode(value: Any): String {
        val code = PREFIX + SafeCrypto.b64(gson.toJson(value).toByteArray(Charsets.UTF_8))
        require(code.length <= MAX_QR_CHARS) { "QR payload is too large" }
        return code
    }

    private fun hashCode(code: String): String = SafeCrypto.b64(SafeCrypto.sha256(code.toByteArray(Charsets.UTF_8)))

    private fun requireKey(value: String) {
        require(SafeCrypto.unb64(value).size == 32) { "Invalid public key" }
    }

    private fun requireCircleName(value: String): String {
        val clean = value.trim().replace(Regex("[\\p{Cntrl}\\r\\n\\t]"), "")
        require(clean.isNotBlank() && clean.length <= 32) { "Circle name must be 1-32 visible characters" }
        return clean
    }

    private fun requirePersonName(value: String): String {
        val clean = value.trim().replace(Regex("[\\p{Cntrl}\\r\\n\\t]"), "")
        require(clean.isNotBlank() && clean.length <= 24) { "Name must be 1-24 visible characters" }
        return clean
    }
}
