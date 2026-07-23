package com.bitchat.android.safe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeProtocolsTest {
    private val wire = SafeWireProtocol()
    private val qr = SafeQrProtocol()
    private val now = 1_800_000_000_000L

    @Test
    fun publicMessage_isSignedAndTamperingIsRejected() {
        val identity = SafeCrypto.generateSigningKeyPair()
        val encoded = wire.encodePublic(identity, "river", "hello", now)

        val decoded = wire.decode(encoded.wire, emptyMap(), identity.publicKey, now)
        val message = (decoded as SafeWireProtocol.Decoded.Message).value
        assertEquals("hello", message.content)
        assertTrue(message.isMine)

        val originalBody = SafeCrypto.b64("hello".toByteArray())
        val changedBody = SafeCrypto.b64("jello".toByteArray())
        val json = String(
            SafeCrypto.unb64(encoded.wire.removePrefix(SafeWireProtocol.PREFIX)),
            Charsets.UTF_8
        ).replace(originalBody, changedBody)
        val tampered = SafeWireProtocol.PREFIX + SafeCrypto.b64(json.toByteArray())
        assertNull(wire.decode(tampered, emptyMap(), identity.publicKey, now))
    }

    @Test
    fun circleMessage_decryptsForMembersAndRejectsUnknownSigner() {
        val circle = qr.createCircle("Medics", "river", now)
        val encoded = wire.encodeCircleMessage(circle, "river", "meet at point blue", now)
        val decoded = wire.decode(encoded.wire, mapOf(circle.id to circle), "unused", now)
        assertEquals(
            "meet at point blue",
            ((decoded as SafeWireProtocol.Decoded.Message).value.content)
        )

        val attackerSigning = SafeCrypto.generateSigningKeyPair()
        val forgedSenderCircle = circle.copy(
            localSigningPrivateKey = attackerSigning.privateKey,
            localSigningPublicKey = attackerSigning.publicKey,
            members = circle.members + CircleMember(
                name = "intruder",
                signingPublicKey = attackerSigning.publicKey,
                role = CircleRole.MEMBER,
                joinedAt = now
            )
        )
        val forged = wire.encodeCircleMessage(forgedSenderCircle, "intruder", "fake", now)
        assertNull(wire.decode(forged.wire, mapOf(circle.id to circle), "unused", now))
    }

    @Test
    fun directMessage_isSignedAndBoundToRecipient() {
        val identity = SafeCrypto.generateSigningKeyPair()
        val recipient = "1122334455667788"
        val encoded = wire.encodeDirect(identity, "river", "private hello", recipient, now)

        val decoded = wire.decode(
            encoded.wire,
            emptyMap(),
            "different-local-signing-key",
            now,
            localPeerId = recipient
        )
        val message = (decoded as SafeWireProtocol.Decoded.Message).value
        assertEquals(SafeMessageScope.DIRECT, message.scope)
        assertEquals("private hello", message.content)
        assertFalse(message.isMine)

        assertNull(
            wire.decode(
                encoded.wire,
                emptyMap(),
                identity.publicKey,
                now,
                localPeerId = "8877665544332211"
            )
        )
    }

    @Test
    fun directMessage_rejectsInvalidRecipientId() {
        val result = runCatching {
            wire.encodeDirect(SafeCrypto.generateSigningKeyPair(), "river", "hello", "not-a-peer", now)
        }
        assertTrue(result.isFailure)
    }

    @Test
    fun repeatedJoinRequest_isStableAndCannotBeApprovedTwice() {
        val circle = qr.createCircle("Medics", "admin", now)
        val offer = qr.createOffer(circle, "admin", now)
        val join = qr.acceptOffer(offer.code, "sam", now + 1_000)
        val resumed = qr.resumePendingJoin(join.pendingJoin, now + 1_500)
        assertEquals(join.code, resumed.code)
        assertEquals(join.pendingJoin.signingPublicKey, resumed.pendingJoin.signingPublicKey)

        val candidate = qr.inspectRequest(
            join.code,
            listOf(offer.pendingInvite),
            listOf(circle),
            now + 2_000
        )
        val approved = qr.approveRequest(candidate, offer.pendingInvite, circle, now + 3_000)
        val second = runCatching {
            qr.approveRequest(candidate, offer.pendingInvite, approved.updatedCircle, now + 4_000)
        }
        assertTrue(second.isFailure)
    }

    @Test
    fun revocation_rotatesKeyAndRejectsOldEpochMessages() {
        val circle = qr.createCircle("Observers", "admin", now)
        val offer = qr.createOffer(circle, "admin", now)
        val join = qr.acceptOffer(offer.code, "sam", now + 1_000)
        val candidate = qr.inspectRequest(join.code, listOf(offer.pendingInvite), listOf(circle), now + 2_000)
        val approved = qr.approveRequest(candidate, offer.pendingInvite, circle, now + 3_000)
        val oldMessage = wire.encodeCircleMessage(approved.updatedCircle, "admin", "before", now + 4_000)

        val reset = qr.revokeMemberAndReset(approved.updatedCircle, approved.member.signingPublicKey)
        assertEquals(approved.updatedCircle.epoch + 1, reset.epoch)
        assertFalse(approved.updatedCircle.groupKey == reset.groupKey)
        assertEquals(1, reset.members.size)
        assertEquals(CircleRole.ADMIN, reset.members.single().role)
        assertNull(wire.decode(oldMessage.wire, mapOf(reset.id to reset), "unused", now + 5_000))
    }

    @Test
    fun circleReset_notifiesOldMemberAndNewerInviteAllowsRejoin() {
        val original = qr.createCircle("Test", "admin", now)
        val firstOffer = qr.createOffer(original, "admin", now)
        val firstJoin = qr.acceptOffer(firstOffer.code, "friend", now + 1_000)
        val firstCandidate = qr.inspectRequest(
            firstJoin.code,
            listOf(firstOffer.pendingInvite),
            listOf(original),
            now + 2_000
        )
        val firstApproval = qr.approveRequest(
            firstCandidate,
            firstOffer.pendingInvite,
            original,
            now + 3_000
        )
        val oldMemberCircle = qr.consumeWelcome(
            firstApproval.welcomeCode,
            listOf(firstJoin.pendingJoin),
            now + 4_000
        ).first

        val reset = qr.revokeMemberAndReset(
            firstApproval.updatedCircle,
            firstApproval.member.signingPublicKey
        )
        val resetWire = wire.encodeCircleReset(reset, now + 5_000)
        val decoded = wire.decode(
            resetWire,
            mapOf(oldMemberCircle.id to oldMemberCircle),
            localPublicSessionKey = "unused",
            now = now + 5_001
        ) as SafeWireProtocol.Decoded.CircleReset
        assertEquals(oldMemberCircle.id, decoded.circleId)
        assertEquals(reset.epoch, decoded.newEpoch)

        val notice = RevokedCircleNotice(
            circleId = reset.id,
            circleName = reset.name,
            adminSigningPublicKey = reset.adminSigningPublicKey,
            requiredEpoch = reset.epoch,
            recordedAt = now + 5_001
        )
        val laterReset = reset.copy(epoch = reset.epoch + 1)
        val laterDecoded = wire.decode(
            wire.encodeCircleReset(laterReset, now + 5_100),
            circles = emptyMap(),
            localPublicSessionKey = "unused",
            now = now + 5_101,
            revokedCircles = mapOf(notice.circleId to notice)
        ) as SafeWireProtocol.Decoded.CircleReset
        assertEquals(laterReset.epoch, laterDecoded.newEpoch)

        val newOffer = qr.createOffer(reset, "admin", now + 6_000)
        val newJoin = qr.acceptOffer(newOffer.code, "friend", now + 7_000)
        assertEquals(reset.epoch, newJoin.circleEpoch)
        assertEquals(
            JoinDisposition.REPLACE_STALE_EPOCH,
            SafeJoinPolicy.evaluate(
                circleId = reset.id,
                offerEpoch = newJoin.circleEpoch,
                offerAdminSigningKey = newJoin.adminSigningPublicKey,
                existingCircle = oldMemberCircle,
                revokedNotice = null
            )
        )

        val secondCandidate = qr.inspectRequest(
            newJoin.code,
            listOf(newOffer.pendingInvite),
            listOf(reset),
            now + 8_000
        )
        val secondApproval = qr.approveRequest(
            secondCandidate,
            newOffer.pendingInvite,
            reset,
            now + 9_000
        )
        val rejoined = qr.consumeWelcome(
            secondApproval.welcomeCode,
            listOf(newJoin.pendingJoin),
            now + 10_000
        ).first
        assertEquals(reset.epoch, rejoined.epoch)
        assertEquals(reset.groupKey, rejoined.groupKey)
        assertTrue(rejoined.members.any { it.name == "friend" })
    }

    @Test
    fun revokedEpochTombstone_rejectsDelayedOldInvite() {
        val circle = qr.createCircle("Test", "admin", now)
        val oldOffer = qr.createOffer(circle, "admin", now)
        val oldJoin = qr.acceptOffer(oldOffer.code, "friend", now + 1_000)
        val notice = RevokedCircleNotice(
            circleId = circle.id,
            circleName = circle.name,
            adminSigningPublicKey = circle.adminSigningPublicKey,
            requiredEpoch = circle.epoch + 1,
            recordedAt = now + 2_000
        )
        val result = runCatching {
            SafeJoinPolicy.evaluate(
                circleId = circle.id,
                offerEpoch = oldJoin.circleEpoch,
                offerAdminSigningKey = oldJoin.adminSigningPublicKey,
                existingCircle = null,
                revokedNotice = notice
            )
        }
        assertTrue(result.isFailure)
    }

    @Test
    fun newcomerHistoryPolicy_rejectsPreSessionAndPreAdmissionMessages() {
        val circle = qr.createCircle("Legal", "admin", now)
        val localMember = circle.members.single().copy(joinedAt = now + 5_000)
        val joinedCircle = circle.copy(members = listOf(localMember))

        assertFalse(SafeHistoryPolicy.allowsPublic(now, now + 1))
        assertTrue(SafeHistoryPolicy.allowsPublic(now + 1, now + 1))
        assertFalse(SafeHistoryPolicy.allowsCircle(joinedCircle, now + 4_999))
        assertTrue(SafeHistoryPolicy.allowsCircle(joinedCircle, now + 5_000))
    }

    @Test
    fun qrAdmission_requiresOfferRequestApprovalAndDeviceBoundWelcome() {
        val adminCircle = qr.createCircle("Legal team", "admin", now)
        val offer = qr.createOffer(adminCircle, "admin", now)

        val rawOfferJson = String(
            SafeCrypto.unb64(offer.code.removePrefix(SafeQrProtocol.PREFIX)),
            Charsets.UTF_8
        )
        assertFalse("The first QR must not contain the group key", rawOfferJson.contains(adminCircle.groupKey))
        assertFalse(rawOfferJson.contains("groupKey"))

        val join = qr.acceptOffer(offer.code, "sam", now + 1_000)
        val candidate = qr.inspectRequest(
            join.code,
            pendingInvites = listOf(offer.pendingInvite),
            circles = listOf(adminCircle),
            now = now + 2_000
        )
        val approval = qr.approveRequest(
            candidate,
            offer.pendingInvite,
            adminCircle,
            now + 3_000
        )
        val (joinedCircle, inviteId) = qr.consumeWelcome(
            approval.welcomeCode,
            pendingJoins = listOf(join.pendingJoin),
            now = now + 4_000
        )

        assertEquals(offer.pendingInvite.inviteId, inviteId)
        assertEquals(adminCircle.groupKey, joinedCircle.groupKey)
        assertEquals(2, joinedCircle.members.size)
        assertFalse(joinedCircle.isLocalAdmin)
        assertTrue(joinedCircle.members.any { it.name == "sam" && it.role == CircleRole.MEMBER })
    }

    @Test
    fun welcomeCannotBeOpenedByDifferentJoinerDevice() {
        val circle = qr.createCircle("Observers", "admin", now)
        val offer = qr.createOffer(circle, "admin", now)
        val intended = qr.acceptOffer(offer.code, "sam", now + 1_000)
        val otherDevice = qr.acceptOffer(offer.code, "sam-copy", now + 1_500)
        val candidate = qr.inspectRequest(
            intended.code,
            listOf(offer.pendingInvite),
            listOf(circle),
            now + 2_000
        )
        val approval = qr.approveRequest(candidate, offer.pendingInvite, circle, now + 3_000)

        val result = runCatching {
            qr.consumeWelcome(
                approval.welcomeCode,
                pendingJoins = listOf(otherDevice.pendingJoin),
                now = now + 4_000
            )
        }
        assertTrue(result.isFailure)
    }

    @Test
    fun expiredOfferIsRejected() {
        val circle = qr.createCircle("Support", "admin", now)
        val offer = qr.createOffer(circle, "admin", now)
        val result = runCatching { qr.acceptOffer(offer.code, "late", now + 6 * 60 * 1_000) }
        assertTrue(result.isFailure)
    }

    @Test
    fun x25519AgreementProducesSameSecret() {
        val alice = SafeCrypto.generateAgreementKeyPair()
        val bob = SafeCrypto.generateAgreementKeyPair()
        val aliceSecret = SafeCrypto.sharedSecret(alice.privateKey, bob.publicKey)
        val bobSecret = SafeCrypto.sharedSecret(bob.privateKey, alice.publicKey)
        assertTrue(aliceSecret.contentEquals(bobSecret))
        assertNotNull(aliceSecret)
    }
}
