package com.bitchat.android.ui

import android.Manifest
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitchat.android.safe.CircleSummary
import com.bitchat.android.safe.CircleMember
import com.bitchat.android.safe.DirectPeer
import com.bitchat.android.safe.QrDisplay
import com.bitchat.android.safe.RevokedCircleNotice
import com.bitchat.android.safe.SafeChatViewModel
import com.bitchat.android.safe.SafeCrypto
import com.bitchat.android.safe.SafeMessage
import com.bitchat.android.safe.SafePublicPolicy
import com.bitchat.android.safe.SafeQrProtocol
import com.bitchat.android.safe.StoredCircle
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val TrustedGreen = Color(0xFF1B8A5A)
private val PublicOrange = Color(0xFFE27A24)
private val DirectBlue = Color(0xFF2F6FD0)

@Composable
fun SafeChatScreen(
    viewModel: SafeChatViewModel,
    onDataWiped: () -> Unit,
    modifier: Modifier = Modifier
) {
    val nickname by viewModel.nickname.collectAsStateWithLifecycle()
    val publicMessages by viewModel.publicMessages.collectAsStateWithLifecycle()
    val publicSendAvailableAt by viewModel.publicSendAvailableAt.collectAsStateWithLifecycle()
    val circles by viewModel.circles.collectAsStateWithLifecycle()
    val revokedCircles by viewModel.revokedCircles.collectAsStateWithLifecycle()
    val circleMessages by viewModel.circleMessages.collectAsStateWithLifecycle()
    val directMessages by viewModel.directMessages.collectAsStateWithLifecycle()
    val directPeers by viewModel.directPeers.collectAsStateWithLifecycle()
    val selectedDirectPeerId by viewModel.selectedDirectPeerId.collectAsStateWithLifecycle()
    val selectedCircleId by viewModel.selectedCircleId.collectAsStateWithLifecycle()
    val connectedCount by viewModel.connectedCount.collectAsStateWithLifecycle()
    val qrDisplay by viewModel.qrDisplay.collectAsStateWithLifecycle()
    val pendingApproval by viewModel.pendingApproval.collectAsStateWithLifecycle()
    val qrProcessing by viewModel.qrProcessing.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    var tab by remember { mutableIntStateOf(0) }
    var showProfile by remember { mutableStateOf(viewModel.needsNicknameSetup) }
    var showCreateCircle by remember { mutableStateOf(false) }
    var manageCircleId by remember { mutableStateOf<String?>(null) }
    var pendingRevocation by remember { mutableStateOf<Pair<String, CircleMember>?>(null) }
    var showQrWorkflow by remember { mutableStateOf(false) }
    var scanMode by remember { mutableStateOf(false) }
    var showWipeConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(qrDisplay) {
        if (qrDisplay != null) {
            scanMode = false
            showQrWorkflow = true
        }
    }
    LaunchedEffect(Unit) {
        viewModel.events.collect { snackbar.showSnackbar(it) }
    }
    LaunchedEffect(Unit) {
        viewModel.qrResults.collect { kind ->
            when (kind) {
                SafeQrProtocol.Kind.OFFER -> scanMode = false
                SafeQrProtocol.Kind.REQUEST -> {
                    scanMode = false
                    showQrWorkflow = false
                }
                SafeQrProtocol.Kind.WELCOME -> {
                    scanMode = false
                    showQrWorkflow = false
                    tab = 2
                }
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            AppHeader(
                nickname = nickname,
                connectedCount = connectedCount,
                onProfile = { showProfile = true }
            )
            TabRow(selectedTabIndex = tab) {
                Tab(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    text = { Text("Public") }
                )
                Tab(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    text = { Text("Direct") }
                )
                Tab(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    text = { Text("Circles") }
                )
            }

            when (tab) {
                0 -> PublicLobby(
                    messages = publicMessages,
                    sendAvailableAt = publicSendAvailableAt,
                    onSend = viewModel::sendPublic,
                    onStartDirect = { peerId ->
                        viewModel.selectDirectPeer(peerId)
                        tab = 1
                    },
                    modifier = Modifier.weight(1f)
                )
                1 -> DirectMessages(
                    peers = directPeers,
                    selectedPeerId = selectedDirectPeerId,
                    messages = selectedDirectPeerId?.let { directMessages[it] }.orEmpty(),
                    onSelectPeer = viewModel::selectDirectPeer,
                    onSend = viewModel::sendDirectMessage,
                    modifier = Modifier.weight(1f)
                )
                else -> TrustedCircles(
                    circles = circles,
                    revokedCircles = revokedCircles,
                    summaries = viewModel.circleSummaries(),
                    selectedCircleId = selectedCircleId,
                    messages = selectedCircleId?.let { circleMessages[it] }.orEmpty(),
                    onSelectCircle = viewModel::selectCircle,
                    onCreateCircle = { showCreateCircle = true },
                    onInvite = { viewModel.createInvite(it) },
                    onManage = { manageCircleId = it },
                    onScan = {
                        scanMode = true
                        showQrWorkflow = true
                    },
                    onSend = viewModel::sendCircleMessage,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (showProfile) {
        ProfileDialog(
            currentName = nickname,
            firstRun = viewModel.needsNicknameSetup,
            onSave = {
                if (viewModel.setNickname(it)) showProfile = false
            },
            onDismiss = { showProfile = false },
            onWipe = {
                showProfile = false
                showWipeConfirm = true
            }
        )
    }

    if (showCreateCircle) {
        CreateCircleDialog(
            onDismiss = { showCreateCircle = false },
            onCreate = {
                if (viewModel.createCircle(it)) showCreateCircle = false
            }
        )
    }

    if (showQrWorkflow) {
        QrWorkflowDialog(
            display = qrDisplay,
            scanMode = scanMode,
            processing = qrProcessing,
            onScanMode = { scanMode = true },
            onCode = {
                viewModel.processScannedCode(it)
            },
            onDismiss = {
                showQrWorkflow = false
                scanMode = false
                viewModel.closeQrDisplay()
            }
        )
    }

    pendingApproval?.let { candidate ->
        AlertDialog(
            onDismissRequest = viewModel::denyPendingJoin,
            icon = { Icon(Icons.Default.Lock, contentDescription = null, tint = TrustedGreen) },
            title = { Text("Approve ${candidate.name}?") },
            text = {
                Column {
                    Text("You scanned this request in person. Verify the name and fingerprint before admitting the device.\n\n${candidate.fingerprint}")
                    if (candidate.existingNameMatch) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Warning: this name already exists in the circle. It may be a wiped/reinstalled device. Compare fingerprints and revoke the old entry first if appropriate.",
                            color = PublicOrange,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = viewModel::approvePendingJoin) { Text("Approve device") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::denyPendingJoin) { Text("Deny") }
            }
        )
    }

    manageCircleId?.let { circleId ->
        circles.firstOrNull { it.id == circleId }?.let { circle ->
            ManageMembersDialog(
                circle = circle,
                onDismiss = { manageCircleId = null },
                onRevoke = { member ->
                    manageCircleId = null
                    pendingRevocation = circle.id to member
                }
            )
        }
    }

    pendingRevocation?.let { (circleId, member) ->
        AlertDialog(
            onDismissRequest = { pendingRevocation = null },
            icon = { Icon(Icons.Default.DeleteForever, contentDescription = null) },
            title = { Text("Revoke ${member.name}?") },
            text = {
                Text(
                    "To revoke access cryptographically, MeshAid will rotate the circle key and temporarily remove every non-admin member. Re-invite the people you still trust. Old members may continue talking only in their abandoned old epoch."
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.revokeCircleMember(circleId, member.signingPublicKey)
                    pendingRevocation = null
                }) { Text("Rotate key & revoke") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRevocation = null }) { Text("Cancel") }
            }
        )
    }

    if (showWipeConfirm) {
        AlertDialog(
            onDismissRequest = { showWipeConfirm = false },
            icon = { Icon(Icons.Default.DeleteForever, contentDescription = null) },
            title = { Text("Delete private data?") },
            text = {
                Text("This permanently deletes Trusted Circles, circle keys, saved circle messages, invites, and your username from this phone.")
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.clearPrivateData()
                    showWipeConfirm = false
                    onDataWiped()
                }) { Text("Delete and close") }
            },
            dismissButton = {
                TextButton(onClick = { showWipeConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun AppHeader(nickname: String, connectedCount: Int, onProfile: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("MeshAid", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                if (connectedCount == 1) "1 nearby mesh peer" else "$connectedCount nearby mesh peers",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(nickname, style = MaterialTheme.typography.labelLarge)
        IconButton(onClick = onProfile) {
            Icon(Icons.Default.Person, contentDescription = "Profile and private-data controls")
        }
    }
}

@Composable
private fun PublicLobby(
    messages: List<SafeMessage>,
    sendAvailableAt: Long,
    onSend: (String) -> Unit,
    onStartDirect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        WarningCard(
            title = "PUBLIC · UNVERIFIED",
            text = "Anyone reachable through the nearby mesh can read, copy, and relay this lobby. Signed aliases prevent message tampering; they do not prove a person's identity."
        )
        MessageList(
            messages = messages,
            emptyText = "No public messages yet. Nearby users appear when Bluetooth finds them.",
            trusted = false,
            onDirect = onStartDirect,
            modifier = Modifier.weight(1f)
        )
        MessageComposer(
            placeholder = "Public message",
            onSend = onSend,
            maxCharacters = SafePublicPolicy.MAX_CHARACTERS,
            cooldownUntil = sendAvailableAt
        )
    }
}

@Composable
private fun DirectMessages(
    peers: List<DirectPeer>,
    selectedPeerId: String?,
    messages: List<SafeMessage>,
    onSelectPeer: (String) -> Unit,
    onSend: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val selected = peers.firstOrNull { it.peerId == selectedPeerId }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            peers.forEach { peer ->
                AssistChip(
                    onClick = { onSelectPeer(peer.peerId) },
                    label = { Text(peer.name) },
                    leadingIcon = {
                        Icon(
                            if (peer.encrypted) Icons.Default.Lock else Icons.Default.Chat,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = if (peer.peerId == selectedPeerId) DirectBlue else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                )
            }
        }

        if (selected == null) {
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Default.Chat, contentDescription = null, modifier = Modifier.size(58.dp), tint = DirectBlue)
                Spacer(Modifier.height(16.dp))
                Text("No direct-message peer", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Wait for a nearby peer, or tap Message on one of their Public Lobby posts.",
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                colors = CardDefaults.cardColors(containerColor = DirectBlue.copy(alpha = 0.10f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = DirectBlue)
                    Column(modifier = Modifier.padding(start = 10.dp)) {
                        Text("PRIVATE · ENCRYPTED · UNVERIFIED", fontWeight = FontWeight.Bold, color = DirectBlue)
                        Text(
                            "${selected.name} · ${selected.fingerprint}",
                            style = MaterialTheme.typography.labelSmall
                        )
                        Text(
                            if (selected.signedIdentitySeen) {
                                "Compare this signed fingerprint in person. The alias alone does not prove identity."
                            } else {
                                "Signed identity pending. Ask this peer to post once in Public, or compare after their first DM."
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            MessageList(
                messages = messages,
                emptyText = if (selected.encrypted) {
                    "Encrypted session ready. No direct messages yet."
                } else {
                    "Establishing an encrypted session. Keep both phones nearby."
                },
                trusted = false,
                direct = true,
                modifier = Modifier.weight(1f)
            )
            MessageComposer(
                placeholder = "Encrypted direct message",
                onSend = { onSend(selected.peerId, it) }
            )
        }
    }
}

@Composable
private fun TrustedCircles(
    circles: List<StoredCircle>,
    revokedCircles: List<RevokedCircleNotice>,
    summaries: List<CircleSummary>,
    selectedCircleId: String?,
    messages: List<SafeMessage>,
    onSelectCircle: (String) -> Unit,
    onCreateCircle: () -> Unit,
    onInvite: (String) -> Unit,
    onManage: (String) -> Unit,
    onScan: () -> Unit,
    onSend: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val selected = circles.firstOrNull { it.id == selectedCircleId }
    val summary = summaries.firstOrNull { it.id == selectedCircleId }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            summaries.forEach { item ->
                AssistChip(
                    onClick = { onSelectCircle(item.id) },
                    label = { Text(item.name) },
                    leadingIcon = {
                        Icon(
                            Icons.Default.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = if (item.id == selectedCircleId) TrustedGreen else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                )
            }
            AssistChip(onClick = onCreateCircle, label = { Text("Create") }, leadingIcon = {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            })
            AssistChip(onClick = onScan, label = { Text("Scan invite") }, leadingIcon = {
                Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
            })
        }

        revokedCircles.forEach { notice ->
            WarningCard(
                title = "${notice.circleName} Â· REJOIN REQUIRED",
                text = "The organizer rotated this circle to epoch ${notice.requiredEpoch}. The obsolete key and membership were removed from this phone. Scan a new organizer invite to rejoin."
            )
        }

        if (selected == null || summary == null) {
            EmptyCircleState(onCreateCircle = onCreateCircle, onScan = onScan, modifier = Modifier.weight(1f))
        } else {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                colors = CardDefaults.cardColors(containerColor = TrustedGreen.copy(alpha = 0.10f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = TrustedGreen)
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text("TRUSTED CIRCLE · ENCRYPTED", fontWeight = FontWeight.Bold, color = TrustedGreen)
                        Text(
                            "${summary.memberCount} approved devices · Admin ${summary.fingerprint}",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    if (summary.isAdmin) {
                        IconButton(onClick = { onManage(summary.id) }) {
                            Icon(Icons.Default.Person, contentDescription = "Manage circle members")
                        }
                        OutlinedButton(onClick = { onInvite(summary.id) }) {
                            Icon(Icons.Default.QrCode, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(" Invite")
                        }
                    }
                }
            }
            MessageList(
                messages = messages,
                emptyText = "No encrypted messages in this circle yet.",
                trusted = true,
                modifier = Modifier.weight(1f)
            )
            MessageComposer(
                placeholder = "Encrypted message",
                onSend = { onSend(selected.id, it) }
            )
        }
    }
}

@Composable
private fun ManageMembersDialog(
    circle: StoredCircle,
    onDismiss: () -> Unit,
    onRevoke: (CircleMember) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Person, contentDescription = null, tint = TrustedGreen) },
        title = { Text("Manage ${circle.name}") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Fingerprints identify member keys. Revocation rotates the group key; all remaining members must be re-invited in this MVP.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(12.dp))
                circle.members.forEach { member ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(member.name, fontWeight = FontWeight.Bold)
                            Text(
                                "${member.role.name.lowercase().replaceFirstChar { it.uppercase() }} · ${SafeCrypto.fingerprint(member.signingPublicKey)}",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        if (member.role != com.bitchat.android.safe.CircleRole.ADMIN) {
                            TextButton(onClick = { onRevoke(member) }) {
                                Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(" Revoke")
                            }
                        }
                    }
                    HorizontalDivider()
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun WarningCard(title: String, text: String) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(12.dp),
        colors = CardDefaults.cardColors(containerColor = PublicOrange.copy(alpha = 0.12f))
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Default.Warning, contentDescription = null, tint = PublicOrange)
            Column(modifier = Modifier.padding(start = 10.dp)) {
                Text(title, fontWeight = FontWeight.Bold, color = PublicOrange)
                Text(text, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun EmptyCircleState(onCreateCircle: () -> Unit, onScan: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(58.dp), tint = TrustedGreen)
        Spacer(Modifier.height(16.dp))
        Text("No Trusted Circles", style = MaterialTheme.typography.titleLarge)
        Text(
            "Create one as an organizer, or scan an in-person QR invitation.",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onCreateCircle) { Text("Create a circle") }
        TextButton(onClick = onScan) { Text("Scan an invitation") }
    }
}

@Composable
private fun MessageList(
    messages: List<SafeMessage>,
    emptyText: String,
    trusted: Boolean,
    direct: Boolean = false,
    onDirect: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (messages.isEmpty()) {
        Box(modifier = modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(emptyText, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        reverseLayout = true,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(messages.asReversed(), key = { it.id }) { message ->
            MessageCard(message = message, trusted = trusted, direct = direct, onDirect = onDirect)
        }
    }
}

@Composable
private fun MessageCard(
    message: SafeMessage,
    trusted: Boolean,
    direct: Boolean,
    onDirect: ((String) -> Unit)?
) {
    val accent = when {
        trusted -> TrustedGreen
        direct -> DirectBlue
        else -> PublicOrange
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (message.isMine) accent.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(message.senderName, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(formatTime(message.timestamp), style = MaterialTheme.typography.labelSmall)
            }
            Text(
                when {
                    trusted -> "Approved device · ${message.senderFingerprint}"
                    direct -> "Encrypted DM · Unverified identity · ${message.senderFingerprint}"
                    else -> "Unverified alias · ${message.senderFingerprint}"
                },
                style = MaterialTheme.typography.labelSmall,
                color = accent
            )
            Spacer(Modifier.height(5.dp))
            Text(message.content)
            if (!trusted && !direct && !message.isMine && message.transportPeerId != null && onDirect != null) {
                TextButton(onClick = { onDirect(message.transportPeerId) }) {
                    Icon(Icons.Default.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(" Message")
                }
            }
        }
    }
}

@Composable
private fun MessageComposer(
    placeholder: String,
    onSend: (String) -> Unit,
    maxCharacters: Int = 1000,
    cooldownUntil: Long = 0L
) {
    var value by remember { mutableStateOf("") }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(cooldownUntil) {
        now = System.currentTimeMillis()
        while (now < cooldownUntil) {
            delay(250)
            now = System.currentTimeMillis()
        }
    }
    val characterCount = SafePublicPolicy.characterCount(value)
    val remainingSeconds = ((cooldownUntil - now + 999) / 1000).coerceAtLeast(0)
    val canSend = value.isNotBlank() && remainingSeconds == 0L
    fun send() {
        val text = value.trim()
        if (text.isNotEmpty() && remainingSeconds == 0L) {
            onSend(text)
            value = ""
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = { if (SafePublicPolicy.characterCount(it) <= maxCharacters) value = it },
            modifier = Modifier.weight(1f),
            placeholder = { Text(placeholder) },
            supportingText = {
                if (maxCharacters == SafePublicPolicy.MAX_CHARACTERS) {
                    Text(
                        if (remainingSeconds > 0) "$characterCount/$maxCharacters Â· wait ${remainingSeconds}s"
                        else "$characterCount/$maxCharacters"
                    )
                }
            },
            maxLines = 4,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { send() })
        )
        FilledIconButton(onClick = { send() }, enabled = canSend, modifier = Modifier.padding(start = 8.dp)) {
            Icon(Icons.Default.Send, contentDescription = "Send")
        }
    }
}

@Composable
private fun ProfileDialog(
    currentName: String,
    firstRun: Boolean,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
    onWipe: () -> Unit
) {
    var name by remember(currentName) { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Person, contentDescription = null) },
        title = { Text(if (firstRun) "Choose a username" else "Profile") },
        text = {
            Column {
                Text("This is a display name, not a verified real-world identity.")
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 24) name = it },
                    label = { Text("Username") },
                    singleLine = true
                )
                if (!firstRun) {
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider()
                    TextButton(onClick = onWipe) {
                        Icon(Icons.Default.DeleteForever, contentDescription = null)
                        Text(" Delete all private data")
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onSave(name) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun CreateCircleDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Lock, contentDescription = null, tint = TrustedGreen) },
        title = { Text("Create Trusted Circle") },
        text = {
            Column {
                Text("Only this organizer device can approve new members in the current MVP.")
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 32) name = it },
                    label = { Text("Circle name") },
                    singleLine = true
                )
            }
        },
        confirmButton = { Button(onClick = { onCreate(name) }, enabled = name.isNotBlank()) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
private fun QrWorkflowDialog(
    display: QrDisplay?,
    scanMode: Boolean,
    processing: Boolean,
    onScanMode: () -> Unit,
    onCode: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val cameraPermission = rememberPermissionState(Manifest.permission.CAMERA)
    var pastedCode by remember { mutableStateOf("") }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (scanMode) Icons.Default.QrCodeScanner else Icons.Default.QrCode,
                        contentDescription = null,
                        tint = TrustedGreen
                    )
                    Text(
                        if (scanMode) "Scan MeshAid code" else display?.title.orEmpty(),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f).padding(horizontal = 10.dp)
                    )
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
                Spacer(Modifier.height(12.dp))

                if (scanMode) {
                    if (cameraPermission.status.isGranted) {
                        Box(
                            modifier = Modifier.fillMaxWidth().weight(1f).background(Color.Black, RoundedCornerShape(18.dp))
                        ) {
                            ScannerView(onScan = { if (!processing) onCode(it) })
                            if (processing) {
                                Column(
                                    modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    CircularProgressIndicator(color = Color.White)
                                    Spacer(Modifier.height(12.dp))
                                    Text("Verifying securelyâ€¦", color = Color.White)
                                }
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(64.dp))
                            Text("Camera access is used only to scan QR codes.", textAlign = TextAlign.Center)
                            Button(onClick = { cameraPermission.launchPermissionRequest() }) { Text("Allow camera") }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = pastedCode,
                        onValueChange = { pastedCode = it },
                        label = { Text("Or paste a MeshAid code") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 2
                    )
                    Button(
                        onClick = { onCode(pastedCode.trim()) },
                        enabled = pastedCode.isNotBlank() && !processing,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Verify pasted code") }
                } else if (display != null) {
                    Text(display.instructions, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(18.dp))
                    Box(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                            Box(modifier = Modifier.padding(16.dp)) {
                                QRCodeImage(data = display.code, size = 290.dp)
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { clipboard.setText(AnnotatedString(display.code)) },
                            modifier = Modifier.weight(1f)
                        ) { Text("Copy code") }
                        Button(onClick = onScanMode, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(" Scan next")
                        }
                    }
                }
            }
        }
    }
}

private fun formatTime(timestamp: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestamp))
