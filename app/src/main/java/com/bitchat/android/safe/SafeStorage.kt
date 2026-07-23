package com.bitchat.android.safe

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.google.gson.Gson
import java.io.ByteArrayOutputStream
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores circle keys and saved circle messages as one authenticated encrypted file.
 * The AES key is non-exportable from Android Keystore and is never serialized with the data.
 */
class SafeStorage(context: Context) {
    companion object {
        private const val KEY_ALIAS = "meshaid_safe_store_key_v1"
        private const val FILE_NAME = "meshaid_safe_store_v1.bin"
        private const val FORMAT_VERSION: Byte = 1
        private val AAD = "MeshAid safe store v1".toByteArray(Charsets.UTF_8)
        private const val MAX_CIRCLES = 20
        private const val MAX_MEMBERS = 50
        private const val MAX_MESSAGES_PER_CIRCLE = 200
    }

    private data class StorageState(
        val nickname: String? = null,
        val circles: List<StoredCircle> = emptyList(),
        val messages: Map<String, List<SafeMessage>> = emptyMap(),
        val pendingInvites: List<PendingInvite> = emptyList(),
        val pendingJoins: List<PendingJoin> = emptyList(),
        val revokedCircles: List<RevokedCircleNotice> = emptyList()
    )

    private val gson = Gson()
    private val atomicFile = AtomicFile(context.noBackupFilesDir.resolve(FILE_NAME))
    private var state: StorageState = readState()

    @Synchronized
    fun getNickname(): String? = state.nickname

    @Synchronized
    fun setNickname(value: String) {
        persist(state.copy(nickname = value))
    }

    @Synchronized
    fun loadCircles(): List<StoredCircle> = state.circles

    @Synchronized
    fun saveCircle(circle: StoredCircle) {
        require(circle.members.size <= MAX_MEMBERS) { "Circle member limit reached" }
        val revoked = state.revokedCircles.firstOrNull { it.circleId == circle.id }
        require(revoked == null || (
            revoked.adminSigningPublicKey == circle.adminSigningPublicKey &&
                circle.epoch >= revoked.requiredEpoch
        )) { "This welcome belongs to an obsolete circle epoch" }
        val circles = state.circles.toMutableList()
        val index = circles.indexOfFirst { it.id == circle.id }
        if (index >= 0) {
            circles[index] = circle
        } else {
            require(circles.size < MAX_CIRCLES) { "Circle limit reached" }
            circles += circle
        }
        persist(state.copy(
            circles = circles,
            revokedCircles = state.revokedCircles.filterNot { it.circleId == circle.id }
        ))
    }

    @Synchronized
    fun addMember(circleId: String, member: CircleMember): StoredCircle? {
        val circle = state.circles.firstOrNull { it.id == circleId } ?: return null
        if (circle.members.any { it.signingPublicKey == member.signingPublicKey }) return circle
        require(circle.members.size < MAX_MEMBERS) { "Circle member limit reached" }
        val updated = circle.copy(members = circle.members + member)
        saveCircle(updated)
        return updated
    }

    @Synchronized
    fun loadCircleMessages(): Map<String, List<SafeMessage>> = state.messages.mapNotNull { (circleId, messages) ->
        val circle = state.circles.firstOrNull { it.id == circleId } ?: return@mapNotNull null
        circleId to messages.filter { SafeHistoryPolicy.allowsCircle(circle, it.timestamp) }
    }.toMap()

    @Synchronized
    fun addCircleMessage(message: SafeMessage) {
        val circleId = message.circleId ?: return
        val messages = state.messages.toMutableMap()
        messages[circleId] = (messages[circleId].orEmpty() + message)
            .distinctBy { it.id }
            .sortedBy { it.timestamp }
            .takeLast(MAX_MESSAGES_PER_CIRCLE)
        persist(state.copy(messages = messages))
    }

    @Synchronized
    fun loadPendingInvites(): List<PendingInvite> = state.pendingInvites

    @Synchronized
    fun savePendingInvite(invite: PendingInvite) {
        val invites = (state.pendingInvites.filterNot { it.inviteId == invite.inviteId } + invite).takeLast(30)
        persist(state.copy(pendingInvites = invites))
    }

    @Synchronized
    fun markInviteConsumed(inviteId: String) {
        val invites = state.pendingInvites.map {
            if (it.inviteId == inviteId) it.copy(consumed = true) else it
        }
        persist(state.copy(pendingInvites = invites))
    }

    @Synchronized
    fun loadPendingJoins(): List<PendingJoin> = state.pendingJoins

    @Synchronized
    fun loadRevokedCircles(): List<RevokedCircleNotice> = state.revokedCircles

    /**
     * Deletes the obsolete group key, messages, and admission state while retaining a minimal
     * authenticated epoch tombstone so a delayed older invitation cannot restore stale access.
     */
    @Synchronized
    fun revokeCircleAccess(circle: StoredCircle, requiredEpoch: Int, now: Long = System.currentTimeMillis()) {
        require(requiredEpoch > circle.epoch) { "Circle reset must advance the epoch" }
        val previous = state.revokedCircles.firstOrNull { it.circleId == circle.id }
        if (previous != null) {
            require(previous.adminSigningPublicKey == circle.adminSigningPublicKey) { "Circle admin identity mismatch" }
        }
        val notice = RevokedCircleNotice(
            circleId = circle.id,
            circleName = circle.name,
            adminSigningPublicKey = circle.adminSigningPublicKey,
            requiredEpoch = maxOf(requiredEpoch, previous?.requiredEpoch ?: 0),
            recordedAt = now
        )
        persist(state.copy(
            circles = state.circles.filterNot { it.id == circle.id },
            messages = state.messages - circle.id,
            pendingInvites = state.pendingInvites.filterNot { it.circleId == circle.id },
            pendingJoins = state.pendingJoins.filterNot { it.circleId == circle.id },
            revokedCircles = state.revokedCircles.filterNot { it.circleId == circle.id } + notice
        ))
    }

    @Synchronized
    fun advanceRevokedCircleNotice(
        notice: RevokedCircleNotice,
        requiredEpoch: Int,
        now: Long = System.currentTimeMillis()
    ) {
        require(requiredEpoch > notice.requiredEpoch) { "Circle reset must advance the revoked epoch" }
        val current = state.revokedCircles.firstOrNull { it.circleId == notice.circleId }
            ?: error("Revoked circle marker is missing")
        require(current.adminSigningPublicKey == notice.adminSigningPublicKey) { "Circle admin identity mismatch" }
        persist(state.copy(
            pendingInvites = state.pendingInvites.filterNot { it.circleId == notice.circleId },
            pendingJoins = state.pendingJoins.filterNot { it.circleId == notice.circleId },
            revokedCircles = state.revokedCircles.map {
                if (it.circleId == notice.circleId) it.copy(requiredEpoch = requiredEpoch, recordedAt = now) else it
            }
        ))
    }

    @Synchronized
    fun savePendingJoin(join: PendingJoin) {
        val joins = (state.pendingJoins.filterNot { it.inviteId == join.inviteId } + join).takeLast(20)
        persist(state.copy(pendingJoins = joins))
    }

    @Synchronized
    fun removePendingJoin(inviteId: String) {
        persist(state.copy(pendingJoins = state.pendingJoins.filterNot { it.inviteId == inviteId }))
    }

    @Synchronized
    fun removePendingForCircle(circleId: String) {
        persist(state.copy(
            pendingInvites = state.pendingInvites.filterNot { it.circleId == circleId },
            pendingJoins = state.pendingJoins.filterNot { it.circleId == circleId }
        ))
    }

    @Synchronized
    fun pruneExpired(now: Long) {
        persist(state.copy(
            pendingInvites = state.pendingInvites.filter { it.expiresAt >= now && !it.consumed },
            pendingJoins = state.pendingJoins.filter { it.expiresAt >= now }
        ))
    }

    @Synchronized
    fun clearAll() {
        state = StorageState()
        atomicFile.delete()
        runCatching {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            keyStore.deleteEntry(KEY_ALIAS)
        }
    }

    private fun persist(updated: StorageState) {
        val plaintext = gson.toJson(updated).toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        cipher.updateAAD(AAD)
        val ciphertext = cipher.doFinal(plaintext)
        val encoded = ByteArrayOutputStream().apply {
            write(FORMAT_VERSION.toInt())
            write(cipher.iv.size)
            write(cipher.iv)
            write(ciphertext)
        }.toByteArray()

        val stream = atomicFile.startWrite()
        try {
            stream.write(encoded)
            stream.fd.sync()
            atomicFile.finishWrite(stream)
            state = updated
        } catch (error: Throwable) {
            atomicFile.failWrite(stream)
            throw error
        }
    }

    private fun readState(): StorageState {
        if (!atomicFile.baseFile.exists()) return StorageState()
        return runCatching {
            val encoded = atomicFile.readFully()
            require(encoded.size > 2 + 12 + 16)
            require(encoded[0] == FORMAT_VERSION)
            val ivSize = encoded[1].toInt() and 0xFF
            require(ivSize == 12 && encoded.size > 2 + ivSize + 16)
            val iv = encoded.copyOfRange(2, 2 + ivSize)
            val ciphertext = encoded.copyOfRange(2 + ivSize, encoded.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            cipher.updateAAD(AAD)
            val json = String(cipher.doFinal(ciphertext), Charsets.UTF_8)
            val decoded = gson.fromJson(json, StorageState::class.java) ?: StorageState()
            // Gson may leave a newly-added collection null when reading an older storage schema.
            decoded.copy(revokedCircles = decoded.revokedCircles.orEmpty())
        }.getOrElse {
            // A missing/invalidated Keystore key makes the ciphertext unrecoverable. Fail
            // closed and remove the unreadable blob instead of using unauthenticated data.
            atomicFile.delete()
            StorageState()
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}
