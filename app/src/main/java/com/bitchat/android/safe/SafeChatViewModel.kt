package com.bitchat.android.safe

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bitchat.android.mesh.MeshDelegate
import com.bitchat.android.mesh.MeshService
import com.bitchat.android.model.BitchatMessage
import com.bitchat.android.services.AppStateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SafeChatViewModel(
    application: Application,
    private val mesh: MeshService
) : AndroidViewModel(application), MeshDelegate {
    companion object {
        private const val TAG = "SafeChatViewModel"
    }

    private val storage = SafeStorage(application.applicationContext)
    private val wireProtocol = SafeWireProtocol()
    private val qrProtocol = SafeQrProtocol()
    private var publicSessionIdentity = SafeCrypto.generateSigningKeyPair()
    private val processedIds = LinkedHashSet<String>()
    private val recentPublicArrivals = mutableMapOf<String, ArrayDeque<Long>>()
    private val lastPublicArrival = mutableMapOf<String, Long>()
    private val lastPublicContent = mutableMapOf<String, Pair<String, Long>>()
    private val safeProfilesByPeer = mutableMapOf<String, Pair<String, String>>()
    private var connectedPeerIds: Set<String> = emptySet()
    private val publicReceiveCutoff = System.currentTimeMillis()
    private var nicknameSetupRequired = storage.getNickname() == null
    private var lastPublicSentAt = 0L

    private val _nickname = MutableStateFlow(
        storage.getNickname() ?: "anon-${SafeCrypto.randomId().take(5).lowercase()}"
    )
    val nickname: StateFlow<String> = _nickname.asStateFlow()

    private val _publicMessages = MutableStateFlow<List<SafeMessage>>(emptyList())
    val publicMessages: StateFlow<List<SafeMessage>> = _publicMessages.asStateFlow()

    private val _publicSendAvailableAt = MutableStateFlow(0L)
    val publicSendAvailableAt: StateFlow<Long> = _publicSendAvailableAt.asStateFlow()

    private val _circles = MutableStateFlow(storage.loadCircles())
    val circles: StateFlow<List<StoredCircle>> = _circles.asStateFlow()

    private val _revokedCircles = MutableStateFlow(storage.loadRevokedCircles())
    val revokedCircles: StateFlow<List<RevokedCircleNotice>> = _revokedCircles.asStateFlow()

    private val _circleMessages = MutableStateFlow(storage.loadCircleMessages())
    val circleMessages: StateFlow<Map<String, List<SafeMessage>>> = _circleMessages.asStateFlow()

    private val _directMessages = MutableStateFlow<Map<String, List<SafeMessage>>>(emptyMap())
    val directMessages: StateFlow<Map<String, List<SafeMessage>>> = _directMessages.asStateFlow()

    private val _directPeers = MutableStateFlow<List<DirectPeer>>(emptyList())
    val directPeers: StateFlow<List<DirectPeer>> = _directPeers.asStateFlow()

    private val _selectedDirectPeerId = MutableStateFlow<String?>(null)
    val selectedDirectPeerId: StateFlow<String?> = _selectedDirectPeerId.asStateFlow()

    private val _selectedCircleId = MutableStateFlow(_circles.value.firstOrNull()?.id)
    val selectedCircleId: StateFlow<String?> = _selectedCircleId.asStateFlow()

    private val _connectedCount = MutableStateFlow(0)
    val connectedCount: StateFlow<Int> = _connectedCount.asStateFlow()

    private val _qrDisplay = MutableStateFlow<QrDisplay?>(null)
    val qrDisplay: StateFlow<QrDisplay?> = _qrDisplay.asStateFlow()

    private val _pendingApproval = MutableStateFlow<JoinCandidate?>(null)
    val pendingApproval: StateFlow<JoinCandidate?> = _pendingApproval.asStateFlow()

    private val _qrProcessing = MutableStateFlow(false)
    val qrProcessing: StateFlow<Boolean> = _qrProcessing.asStateFlow()

    private val _qrResults = MutableSharedFlow<SafeQrProtocol.Kind>(extraBufferCapacity = 4)
    val qrResults = _qrResults.asSharedFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 12)
    val events = _events.asSharedFlow()

    val needsNicknameSetup: Boolean
        get() = nicknameSetupRequired

    init {
        // The MeshAid UI owns the delegate. The legacy delegate vibrated before MeshAid could
        // authenticate/reject a circle packet, leaking feedback for revoked old-epoch traffic.
        mesh.delegate = this
        storage.setNickname(_nickname.value)
        storage.pruneExpired(System.currentTimeMillis())
        viewModelScope.launch {
            AppStateStore.peers.collect { peers ->
                connectedPeerIds = peers.filterNot { it.equals(mesh.myPeerID, ignoreCase = true) }.toSet()
                _connectedCount.value = connectedPeerIds.size
                refreshDirectPeers()
            }
        }
        viewModelScope.launch {
            AppStateStore.publicMessages.collect { messages ->
                messages.forEach {
                    processIncomingWire(
                        wire = it.content,
                        transportPeerId = it.senderPeerID,
                        privateTransport = false
                    )
                }
            }
        }
        viewModelScope.launch {
            AppStateStore.privateMessages.collect { messagesByPeer ->
                messagesByPeer.forEach { (peerId, messages) ->
                    messages.forEach {
                        processIncomingWire(
                            wire = it.content,
                            transportPeerId = peerId,
                            privateTransport = true
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(2_000)
                if (_directPeers.value.isNotEmpty()) refreshDirectPeers()
            }
        }
    }

    fun circleSummaries(): List<CircleSummary> = _circles.value.map { circle ->
        CircleSummary(
            id = circle.id,
            name = circle.name,
            memberCount = circle.members.size,
            isAdmin = circle.isLocalAdmin,
            fingerprint = SafeCrypto.fingerprint(circle.adminSigningPublicKey)
        )
    }

    fun selectCircle(circleId: String) {
        if (_circles.value.any { it.id == circleId }) _selectedCircleId.value = circleId
    }

    fun selectDirectPeer(peerId: String) {
        if (peerId.equals(mesh.myPeerID, ignoreCase = true)) return
        _selectedDirectPeerId.value = peerId
        runCatching {
            if (!mesh.hasEstablishedSession(peerId)) mesh.initiateNoiseHandshake(peerId)
        }
        refreshDirectPeers()
    }

    fun setNickname(value: String): Boolean {
        val clean = value.trim().replace(Regex("[\\p{Cntrl}\\r\\n\\t]"), "")
        if (clean.isBlank() || clean.length > 24) {
            _events.tryEmit("Username must be 1-24 visible characters")
            return false
        }
        storage.setNickname(clean)
        _nickname.value = clean
        nicknameSetupRequired = false
        return true
    }

    fun createCircle(name: String): Boolean {
        return runCatching {
            val circle = qrProtocol.createCircle(name, _nickname.value)
            storage.saveCircle(circle)
            refreshCircles()
            _selectedCircleId.value = circle.id
            _events.tryEmit("Trusted Circle created")
            true
        }.getOrElse {
            _events.tryEmit(it.message ?: "Could not create circle")
            false
        }
    }

    fun sendPublic(content: String) {
        val now = System.currentTimeMillis()
        val remaining = SafePublicPolicy.remainingSendDelayMs(lastPublicSentAt, now)
        if (remaining > 0) {
            _events.tryEmit("Public Lobby cooldown: wait ${(remaining + 999) / 1000}s")
            return
        }
        runCatching {
            val clean = SafePublicPolicy.requireValidContent(content)
            val encoded = wireProtocol.encodePublic(publicSessionIdentity, _nickname.value, clean, now)
            addPublicMessage(encoded.message)
            mesh.sendMessage(encoded.wire)
            lastPublicSentAt = now
            _publicSendAvailableAt.value = now + SafePublicPolicy.SEND_COOLDOWN_MS
        }.onFailure { _events.tryEmit(it.message ?: "Message could not be sent") }
    }

    fun sendCircleMessage(circleId: String, content: String) {
        runCatching {
            val circle = _circles.value.firstOrNull { it.id == circleId } ?: error("Circle not found")
            val encoded = wireProtocol.encodeCircleMessage(circle, _nickname.value, content)
            addCircleMessage(encoded.message)
            mesh.sendMessage(encoded.wire)
        }.onFailure { _events.tryEmit(it.message ?: "Message could not be sent") }
    }

    fun sendDirectMessage(peerId: String, content: String) {
        val encoded = runCatching {
            wireProtocol.encodeDirect(
                identity = publicSessionIdentity,
                nickname = _nickname.value,
                content = content,
                recipientPeerId = peerId
            )
        }.getOrElse {
            _events.tryEmit(it.message ?: "Direct message could not be prepared")
            return
        }

        viewModelScope.launch {
            if (peerId !in connectedPeerIds) {
                _events.tryEmit("That peer is no longer reachable")
                return@launch
            }

            if (!ensureDirectSession(peerId)) {
                Log.w(TAG, "DM session failed for $peerId; state=${runCatching { mesh.getSessionState(peerId) }.getOrNull()}")
                _events.tryEmit("Could not establish an encrypted session. Keep both phones nearby and retry.")
                refreshDirectPeers()
                return@launch
            }

            val peerName = directPeerName(peerId)
            Log.d(TAG, "Sending MeshAid DM ${encoded.message.id} to $peerId (${encoded.wire.toByteArray().size} bytes)")
            mesh.sendPrivateMessage(encoded.wire, peerId, peerName, encoded.message.id)
            addDirectMessage(
                peerId,
                encoded.message.copy(transportPeerId = peerId)
            )
            refreshDirectPeers()
        }
    }

    private suspend fun ensureDirectSession(peerId: String): Boolean {
        if (runCatching { mesh.hasEstablishedSession(peerId) }.getOrDefault(false)) {
            Log.d(TAG, "DM session already established with $peerId")
            return true
        }
        _events.tryEmit("Securing the direct connection...")

        repeat(3) { round ->
            if (peerId !in connectedPeerIds) return false
            runCatching {
                Log.d(TAG, "DM handshake round ${round + 1} for $peerId; state=${mesh.getSessionState(peerId)}")
                if (round == 0) mesh.initiateNoiseHandshake(peerId)
                else mesh.restartNoiseHandshake(peerId)
            }.onFailure { Log.w(TAG, "DM handshake round ${round + 1} failed to start for $peerId", it) }
            repeat(20) {
                delay(500)
                if (runCatching { mesh.hasEstablishedSession(peerId) }.getOrDefault(false)) {
                    refreshDirectPeers()
                    return true
                }
                if (peerId !in connectedPeerIds) return false
            }
        }
        return false
    }

    fun createInvite(circleId: String) {
        runCatching {
            storage.pruneExpired(System.currentTimeMillis())
            val circle = _circles.value.firstOrNull { it.id == circleId } ?: error("Circle not found")
            val result = qrProtocol.createOffer(circle, _nickname.value)
            storage.savePendingInvite(result.pendingInvite)
            // Re-announce an already-rotated epoch whenever the admin creates a rejoin invite.
            // This repairs devices that were offline during the original revocation broadcast.
            if (circle.epoch > 1) mesh.sendMessage(wireProtocol.encodeCircleReset(circle))
            _qrDisplay.value = QrDisplay(
                title = "1 of 3 · Invite offer",
                instructions = "The joining person scans this. It expires in 5 minutes and contains no circle key.",
                code = result.code
            )
        }.onFailure { _events.tryEmit(it.message ?: "Could not create invitation") }
    }

    fun processScannedCode(code: String) {
        if (_qrProcessing.value) return
        _qrProcessing.value = true
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
            storage.pruneExpired(System.currentTimeMillis())
            val kind = qrProtocol.kindOf(code) ?: error("This is not a supported MeshAid QR code")
            when (kind) {
                SafeQrProtocol.Kind.OFFER -> {
                    val fresh = qrProtocol.acceptOffer(code, _nickname.value)
                    val existingCircle = _circles.value.firstOrNull { it.id == fresh.pendingJoin.circleId }
                    val revokedNotice = storage.loadRevokedCircles().firstOrNull {
                        it.circleId == fresh.pendingJoin.circleId
                    }
                    when (SafeJoinPolicy.evaluate(
                        circleId = fresh.pendingJoin.circleId,
                        offerEpoch = fresh.circleEpoch,
                        offerAdminSigningKey = fresh.adminSigningPublicKey,
                        existingCircle = existingCircle,
                        revokedNotice = revokedNotice
                    )) {
                        JoinDisposition.REPLACE_STALE_EPOCH -> {
                            storage.revokeCircleAccess(requireNotNull(existingCircle), fresh.circleEpoch)
                            refreshCircles()
                            _circleMessages.value = storage.loadCircleMessages()
                            _events.tryEmit("${fresh.circleName} was reset. Creating a rejoin request for epoch ${fresh.circleEpoch}.")
                        }
                        JoinDisposition.NEW_JOIN -> Unit
                    }
                    var existing = storage.loadPendingJoins().firstOrNull {
                        it.circleId == fresh.pendingJoin.circleId
                    }
                    if (existing != null && existing.circleEpoch != fresh.circleEpoch) {
                        storage.removePendingForCircle(fresh.pendingJoin.circleId)
                        existing = null
                    }
                    val result = when {
                        existing == null -> fresh
                        existing.offerCode == code -> qrProtocol.resumePendingJoin(existing)
                        else -> error("A join request for this circle is already pending")
                    }
                    storage.savePendingJoin(result.pendingJoin)
                    _qrDisplay.value = QrDisplay(
                        title = "2 of 3 · Join request",
                        instructions = "Show this code back to the organizer. Organizer: ${result.adminFingerprint}",
                        code = result.code
                    )
                    _events.tryEmit("Offer verified for ${result.circleName}")
                }

                SafeQrProtocol.Kind.REQUEST -> {
                    val candidate = qrProtocol.inspectRequest(
                        code = code,
                        pendingInvites = storage.loadPendingInvites(),
                        circles = _circles.value
                    )
                    _qrDisplay.value = null
                    _pendingApproval.value = candidate
                }

                SafeQrProtocol.Kind.WELCOME -> {
                    val (circle, inviteId) = qrProtocol.consumeWelcome(code, storage.loadPendingJoins())
                    storage.saveCircle(circle)
                    storage.removePendingJoin(inviteId)
                    refreshCircles()
                    _selectedCircleId.value = circle.id
                    _qrDisplay.value = null
                    _events.tryEmit("Joined ${circle.name}. Messages now show as Trusted Circle.")
                }

            }
            kind
            }.onSuccess {
                _qrResults.emit(it)
            }.onFailure {
                _events.emit(it.message ?: "QR code could not be verified")
            }
            _qrProcessing.value = false
        }
    }

    fun approvePendingJoin() {
        val candidate = _pendingApproval.value ?: return
        runCatching {
            val invite = storage.loadPendingInvites().firstOrNull { it.inviteId == candidate.inviteId }
                ?: error("Invitation expired")
            val circle = _circles.value.firstOrNull { it.id == candidate.circleId }
                ?: error("Circle not found")
            val result = qrProtocol.approveRequest(candidate, invite, circle)
            storage.saveCircle(result.updatedCircle)
            storage.markInviteConsumed(invite.inviteId)
            refreshCircles()

            // Existing members learn the new signing key through the encrypted circle channel.
            val membershipUpdate = wireProtocol.encodeMemberAdded(
                circle = result.updatedCircle,
                member = result.member,
                adminName = _nickname.value
            )
            mesh.sendMessage(membershipUpdate)

            _pendingApproval.value = null
            _qrDisplay.value = QrDisplay(
                title = "3 of 3 · Welcome",
                instructions = "Approved. The joining person scans this final code. It is encrypted specifically to their device.",
                code = result.welcomeCode
            )
        }.onFailure {
            _pendingApproval.value = null
            _events.tryEmit(it.message ?: "Join request could not be approved")
        }
    }

    fun denyPendingJoin() {
        _pendingApproval.value = null
        _events.tryEmit("Join request denied")
    }

    fun revokeCircleMember(circleId: String, memberSigningKey: String) {
        runCatching {
            val circle = _circles.value.firstOrNull { it.id == circleId }
                ?: error("Circle not found")
            val reset = qrProtocol.revokeMemberAndReset(circle, memberSigningKey)
            val resetAnnouncement = wireProtocol.encodeCircleReset(reset)
            storage.removePendingForCircle(circleId)
            storage.saveCircle(reset)
            refreshCircles()
            mesh.sendMessage(resetAnnouncement)
            _events.tryEmit("Access revoked and circle key rotated. Re-invite the members you still trust.")
        }.onFailure {
            _events.tryEmit(it.message ?: "Member could not be revoked")
        }
    }

    fun closeQrDisplay() {
        _qrDisplay.value = null
    }

    fun clearPrivateData() {
        storage.clearAll()
        publicSessionIdentity = SafeCrypto.generateSigningKeyPair()
        processedIds.clear()
        recentPublicArrivals.clear()
        lastPublicArrival.clear()
        lastPublicContent.clear()
        lastPublicSentAt = 0L
        _publicSendAvailableAt.value = 0L
        safeProfilesByPeer.clear()
        connectedPeerIds = emptySet()
        _publicMessages.value = emptyList()
        _circles.value = emptyList()
        _revokedCircles.value = emptyList()
        _circleMessages.value = emptyMap()
        _directMessages.value = emptyMap()
        _directPeers.value = emptyList()
        _selectedDirectPeerId.value = null
        _selectedCircleId.value = null
        _qrDisplay.value = null
        _pendingApproval.value = null
        _nickname.value = "anon-${SafeCrypto.randomId().take(5).lowercase()}"
        nicknameSetupRequired = true
    }

    private fun processIncomingWire(
        wire: String,
        transportPeerId: String?,
        privateTransport: Boolean
    ) {
        if (!wire.startsWith(SafeWireProtocol.PREFIX)) return
        val circlesById = _circles.value.associateBy { it.id }
        when (val decoded = wireProtocol.decode(
            wire = wire,
            circles = circlesById,
            localPublicSessionKey = publicSessionIdentity.publicKey,
            localPeerId = mesh.myPeerID,
            revokedCircles = _revokedCircles.value.associateBy { it.circleId }
        )) {
            is SafeWireProtocol.Decoded.Message -> {
                var message = decoded.value
                when (message.scope) {
                    SafeMessageScope.PUBLIC -> {
                        if (privateTransport) return
                        if (!SafeHistoryPolicy.allowsPublic(message.timestamp, publicReceiveCutoff)) return
                        if (!rememberMessage(message.id)) return
                        if (!transportPeerId.isNullOrBlank()) {
                            safeProfilesByPeer[transportPeerId] = message.senderName to message.senderFingerprint
                            message = message.copy(transportPeerId = transportPeerId)
                            refreshDirectPeers()
                        }
                        if (allowPublicArrival(message.senderFingerprint, message.content)) addPublicMessage(message)
                    }
                    SafeMessageScope.DIRECT -> {
                        if (!privateTransport || transportPeerId.isNullOrBlank()) return
                        if (!rememberMessage(message.id)) return
                        val expected = safeProfilesByPeer[transportPeerId]?.second
                        if (expected != null && expected != message.senderFingerprint) {
                            _events.tryEmit("Blocked a DM because that peer's signed identity changed")
                            return
                        }
                        safeProfilesByPeer[transportPeerId] = message.senderName to message.senderFingerprint
                        message = message.copy(transportPeerId = transportPeerId)
                        addDirectMessage(transportPeerId, message)
                        refreshDirectPeers()
                    }
                    SafeMessageScope.TRUSTED_CIRCLE -> {
                        if (privateTransport || !rememberMessage(message.id)) return
                        val circle = _circles.value.firstOrNull { it.id == message.circleId } ?: return
                        if (!SafeHistoryPolicy.allowsCircle(circle, message.timestamp)) return
                        addCircleMessage(message)
                    }
                }
            }

            is SafeWireProtocol.Decoded.MemberAdded -> {
                if (!rememberMessage("member:${decoded.circleId}:${decoded.member.signingPublicKey}")) return
                storage.addMember(decoded.circleId, decoded.member)
                refreshCircles()
                _events.tryEmit("${decoded.member.name} joined a Trusted Circle")
            }

            is SafeWireProtocol.Decoded.CircleReset -> {
                if (!rememberMessage("reset:${decoded.id}")) return
                val circle = _circles.value.firstOrNull { it.id == decoded.circleId }
                val revoked = _revokedCircles.value.firstOrNull { it.circleId == decoded.circleId }
                when {
                    circle != null -> storage.revokeCircleAccess(circle, decoded.newEpoch)
                    revoked != null -> storage.advanceRevokedCircleNotice(revoked, decoded.newEpoch)
                    else -> return
                }
                refreshCircles()
                _circleMessages.value = storage.loadCircleMessages()
                val circleName = circle?.name ?: revoked?.circleName ?: "A Trusted Circle"
                _events.tryEmit("$circleName was reset by the organizer. Scan a new invite to rejoin.")
            }

            null -> Unit
        }
    }

    private fun allowPublicArrival(fingerprint: String, content: String): Boolean {
        val now = System.currentTimeMillis()
        val queue = recentPublicArrivals.getOrPut(fingerprint) { ArrayDeque() }
        while (queue.isNotEmpty() && queue.first() < now - SafePublicPolicy.INBOUND_WINDOW_MS) queue.removeFirst()
        val previousArrival = lastPublicArrival[fingerprint]
        if (previousArrival != null && now - previousArrival < SafePublicPolicy.INBOUND_MIN_INTERVAL_MS) return false
        val duplicateKey = SafePublicPolicy.normalizedDuplicateKey(content)
        val previousContent = lastPublicContent[fingerprint]
        if (previousContent != null && previousContent.first == duplicateKey &&
            now - previousContent.second < SafePublicPolicy.DUPLICATE_WINDOW_MS
        ) return false
        if (queue.size >= SafePublicPolicy.MAX_INBOUND_PER_WINDOW) return false
        queue.addLast(now)
        lastPublicArrival[fingerprint] = now
        lastPublicContent[fingerprint] = duplicateKey to now
        return true
    }

    private fun rememberMessage(id: String): Boolean {
        if (!processedIds.add(id)) return false
        while (processedIds.size > 2_000) {
            val first = processedIds.firstOrNull() ?: break
            processedIds.remove(first)
        }
        return true
    }

    private fun addPublicMessage(message: SafeMessage) {
        rememberMessage(message.id)
        _publicMessages.value = (_publicMessages.value + message)
            .distinctBy { it.id }
            .sortedBy { it.timestamp }
            .takeLast(300)
    }

    private fun addCircleMessage(message: SafeMessage) {
        rememberMessage(message.id)
        storage.addCircleMessage(message)
        _circleMessages.value = storage.loadCircleMessages()
    }

    private fun addDirectMessage(peerId: String, message: SafeMessage) {
        val updated = _directMessages.value.toMutableMap()
        updated[peerId] = (updated[peerId].orEmpty() + message)
            .distinctBy { it.id }
            .sortedBy { it.timestamp }
            .takeLast(300)
        _directMessages.value = updated
        if (_selectedDirectPeerId.value == null) _selectedDirectPeerId.value = peerId
    }

    private fun refreshDirectPeers() {
        val knownPeerIds = (connectedPeerIds + _directMessages.value.keys)
            .filterNot { it.equals(mesh.myPeerID, ignoreCase = true) }
        val nicknames = runCatching { mesh.getPeerNicknames() }.getOrDefault(emptyMap())
        _directPeers.value = knownPeerIds.map { peerId ->
            val signedProfile = safeProfilesByPeer[peerId]
            DirectPeer(
                peerId = peerId,
                name = signedProfile?.first ?: nicknames[peerId] ?: "peer-${peerId.take(6)}",
                fingerprint = signedProfile?.second ?: formatTransportFingerprint(
                    runCatching { mesh.getPeerFingerprint(peerId) }.getOrNull()
                ),
                encrypted = runCatching { mesh.hasEstablishedSession(peerId) }.getOrDefault(false),
                signedIdentitySeen = signedProfile != null
            )
        }.sortedWith(compareByDescending<DirectPeer> { it.peerId in connectedPeerIds }.thenBy { it.name.lowercase() })

        if (_selectedDirectPeerId.value == null) {
            _selectedDirectPeerId.value = _directPeers.value.firstOrNull()?.peerId
        }
    }

    private fun directPeerName(peerId: String): String =
        _directPeers.value.firstOrNull { it.peerId == peerId }?.name ?: "peer-${peerId.take(6)}"

    private fun formatTransportFingerprint(value: String?): String {
        val hex = value.orEmpty().filter { it.isDigit() || it.lowercaseChar() in 'a'..'f' }
        if (hex.length < 20) return "Identity pending"
        return hex.take(20).uppercase().chunked(4).joinToString(" ")
    }

    private fun refreshCircles() {
        _circles.value = storage.loadCircles()
        _revokedCircles.value = storage.loadRevokedCircles()
        if (_selectedCircleId.value !in _circles.value.map { it.id }) {
            _selectedCircleId.value = _circles.value.firstOrNull()?.id
        }
    }

    // AppStateStore is populated by the transport before these callbacks. Keeping a MeshAid-owned
    // delegate prevents the legacy UI from vibrating/notifying for packets that SafeWireProtocol
    // later rejects (including revoked members' old-epoch ciphertext).
    override fun didReceiveMessage(message: BitchatMessage) = Unit

    override fun didUpdatePeerList(peers: List<String>) = Unit

    override fun didReceiveChannelLeave(channel: String, fromPeer: String) = Unit

    override fun didReceiveDeliveryAck(messageID: String, recipientPeerID: String) = Unit

    override fun didReceiveReadReceipt(messageID: String, recipientPeerID: String) = Unit

    override fun decryptChannelMessage(encryptedContent: ByteArray, channel: String): String? = null

    override fun getNickname(): String = _nickname.value

    override fun isFavorite(peerID: String): Boolean = false

    override fun onCleared() {
        if (mesh.delegate === this) mesh.delegate = null
        super.onCleared()
    }
}
