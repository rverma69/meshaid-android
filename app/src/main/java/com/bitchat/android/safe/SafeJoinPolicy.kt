package com.bitchat.android.safe

enum class JoinDisposition { NEW_JOIN, REPLACE_STALE_EPOCH }

/** Decides whether an authenticated offer is new, current/duplicate, or a valid newer epoch. */
object SafeJoinPolicy {
    fun evaluate(
        circleId: String,
        offerEpoch: Int,
        offerAdminSigningKey: String,
        existingCircle: StoredCircle?,
        revokedNotice: RevokedCircleNotice?
    ): JoinDisposition {
        require(offerEpoch > 0) { "Invitation has an invalid circle epoch" }
        if (existingCircle != null) {
            require(existingCircle.id == circleId) { "Invitation circle mismatch" }
            require(existingCircle.adminSigningPublicKey == offerAdminSigningKey) {
                "Organizer identity changed for this circle"
            }
            require(offerEpoch > existingCircle.epoch) {
                "This device is already part of the current circle epoch"
            }
            return JoinDisposition.REPLACE_STALE_EPOCH
        }
        if (revokedNotice != null) {
            require(revokedNotice.circleId == circleId) { "Invitation circle mismatch" }
            require(revokedNotice.adminSigningPublicKey == offerAdminSigningKey) {
                "Organizer identity changed for this circle"
            }
            require(offerEpoch >= revokedNotice.requiredEpoch) {
                "This invitation belongs to an obsolete circle epoch"
            }
        }
        return JoinDisposition.NEW_JOIN
    }
}
