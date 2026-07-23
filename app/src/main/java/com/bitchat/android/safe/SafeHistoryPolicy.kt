package com.bitchat.android.safe

/** Prevents store-and-forward replay from becoming unwanted history for a newcomer. */
object SafeHistoryPolicy {
    fun allowsPublic(messageTimestamp: Long, sessionStartedAt: Long): Boolean =
        messageTimestamp >= sessionStartedAt

    fun allowsCircle(circle: StoredCircle, messageTimestamp: Long): Boolean {
        val localJoinedAt = circle.members.firstOrNull {
            it.signingPublicKey == circle.localSigningPublicKey
        }?.joinedAt ?: return false
        return messageTimestamp >= localJoinedAt
    }
}
