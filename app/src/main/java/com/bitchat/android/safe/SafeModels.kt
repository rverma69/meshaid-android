package com.bitchat.android.safe

data class SafeKeyPair(
    val privateKey: String,
    val publicKey: String
)

enum class CircleRole {
    ADMIN,
    MEMBER
}

data class CircleMember(
    val name: String,
    val signingPublicKey: String,
    val role: CircleRole,
    val joinedAt: Long
)

data class StoredCircle(
    val id: String,
    val name: String,
    val epoch: Int,
    val groupKey: String,
    val adminSigningPublicKey: String,
    val localSigningPrivateKey: String,
    val localSigningPublicKey: String,
    val localAgreementPrivateKey: String,
    val localAgreementPublicKey: String,
    val members: List<CircleMember>,
    val createdAt: Long
) {
    val isLocalAdmin: Boolean
        get() = localSigningPublicKey == adminSigningPublicKey
}

enum class SafeMessageScope {
    PUBLIC,
    DIRECT,
    TRUSTED_CIRCLE
}

data class SafeMessage(
    val id: String,
    val senderName: String,
    val senderFingerprint: String,
    val content: String,
    val timestamp: Long,
    val scope: SafeMessageScope,
    val circleId: String? = null,
    val isMine: Boolean = false,
    val transportPeerId: String? = null
)

data class DirectPeer(
    val peerId: String,
    val name: String,
    val fingerprint: String,
    val encrypted: Boolean,
    val signedIdentitySeen: Boolean
)

data class PendingInvite(
    val inviteId: String,
    val circleId: String,
    val circleEpoch: Int = 0,
    val offerHash: String,
    val expiresAt: Long,
    val consumed: Boolean = false
)

data class PendingJoin(
    val inviteId: String,
    val circleId: String,
    val circleEpoch: Int = 0,
    val offerHash: String,
    val offerCode: String,
    val expiresAt: Long,
    val localName: String,
    val signingPrivateKey: String,
    val signingPublicKey: String,
    val agreementPrivateKey: String,
    val agreementPublicKey: String
)

/** Persistent marker that an old circle key/epoch must never be used again on this device. */
data class RevokedCircleNotice(
    val circleId: String,
    val circleName: String,
    val adminSigningPublicKey: String,
    val requiredEpoch: Int,
    val recordedAt: Long
)

data class QrDisplay(
    val title: String,
    val instructions: String,
    val code: String
)

data class JoinCandidate(
    val name: String,
    val fingerprint: String,
    val requestCode: String,
    val inviteId: String,
    val circleId: String,
    val existingNameMatch: Boolean = false
)

data class CircleSummary(
    val id: String,
    val name: String,
    val memberCount: Int,
    val isAdmin: Boolean,
    val fingerprint: String
)
