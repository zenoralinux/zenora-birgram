package org.gaziz.birgram

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private data class DemoChat(
    val id: Long,
    val name: String,
    val initials: String,
    val preview: String,
    val time: String,
    val unread: Int = 0,
    val online: Boolean = false,
    val archived: Boolean = false,
    val group: Boolean = false,
    val color: Color
)

private data class DemoMessage(
    val text: String,
    val outgoing: Boolean,
    val time: String,
    val kind: String = "text"
)

private val offlineChats = listOf(
    DemoChat(1, "Alex Morgan", "AM", "Are we still meeting tomorrow?", "17:42", 2, true, color = Color(0xFF3977B8)),
    DemoChat(2, "Design Team", "DT", "Maya: The new mockups look great", "17:26", 8, group = true, color = Color(0xFF8A61B5)),
    DemoChat(3, "Sofia Chen", "SC", "Sent a photo", "16:58", online = true, color = Color(0xFFB36C56)),
    DemoChat(4, "BirGram News", "BN", "A new update is available", "15:31", group = true, color = Color(0xFF2D937D)),
    DemoChat(5, "Daniel Wilson", "DW", "Voice message", "14:09", color = Color(0xFF547B66)),
    DemoChat(6, "Weekend Plans", "WP", "Nora: Perfect, see you there!", "Yesterday", group = true, color = Color(0xFFB38B42)),
    DemoChat(7, "Saved Messages", "★", "Your notes and saved files", "Mon", color = Color(0xFF607D9B)),
    DemoChat(8, "Old project", "OP", "Archived conversation preview", "Nov 28", archived = true, group = true, color = Color(0xFF777777))
)

private fun demoMessages(chatId: Long): List<DemoMessage> = when (chatId) {
    2L -> listOf(
        DemoMessage("Morning everyone 👋", false, "09:12"),
        DemoMessage("I've uploaded the first draft.", false, "09:14"),
        DemoMessage("Looks clean. I'll review the details today.", true, "09:18"),
        DemoMessage("📎 Brand-guidelines.pdf", false, "09:26", "document"),
        DemoMessage("New version is ready.", true, "10:02"),
        DemoMessage("Thanks! The team can review it now.", false, "10:05")
    )
    3L -> listOf(
        DemoMessage("Did you see the pictures from yesterday?", false, "16:41"),
        DemoMessage("Yes! The colors look amazing.", true, "16:44"),
        DemoMessage("Photo preview", false, "16:58", "photo")
    )
    5L -> listOf(
        DemoMessage("Can you send me the details?", true, "13:58"),
        DemoMessage("Sure, here is a short voice note.", false, "14:09", "voice")
    )
    else -> listOf(
        DemoMessage("Hey! Welcome to this offline BirGram preview.", false, "17:35"),
        DemoMessage("You can explore the chat UI without connecting to Telegram.", true, "17:38"),
        DemoMessage("Try the input below. Messages stay on this demo screen.", false, "17:40"),
        DemoMessage("Everything here is sample data stored locally in the app.", true, "17:42"),
        DemoMessage("Sticker preview", false, "17:45", "sticker")
    )
}

@Composable
fun OfflineDemoScreen(
    isDarkTheme: Boolean,
    onThemeChange: (Boolean) -> Unit,
    onConnectTelegram: () -> Unit
) {
    var page by rememberSaveable { mutableStateOf("chats") }
    var selectedChatId by rememberSaveable { mutableStateOf(1L) }
    var searchText by rememberSaveable { mutableStateOf("") }
    var authStep by rememberSaveable { mutableStateOf(0) }
    var phone by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var messageText by rememberSaveable { mutableStateOf("") }
    var attachmentMenu by remember { mutableStateOf(false) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val messages = remember(selectedChatId) { mutableStateListOf<DemoMessage>().apply { addAll(demoMessages(selectedChatId)) } }
    val selectedChat = offlineChats.firstOrNull { it.id == selectedChatId } ?: offlineChats.first()
    val visibleChats = when (page) {
        "archive" -> offlineChats.filter { it.archived }
        "search" -> offlineChats.filter {
            !it.archived && (searchText.isBlank() || it.name.contains(searchText, true) || it.preview.contains(searchText, true))
        }
        else -> offlineChats.filter { !it.archived }
    }

    fun openPage(target: String) {
        page = target
        scope.launch { drawerState.close() }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Column(
                    modifier = Modifier.fillMaxHeight().width(304.dp).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DemoAvatar("B", Color(0xFF2AABEE), 48.dp)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text("BirGram", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("Offline UI preview", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    DemoDrawerItem("Chats", "💬", page == "chats") { openPage("chats") }
                    DemoDrawerItem("Archived chats", "▣", page == "archive") { openPage("archive") }
                    DemoDrawerItem("Search", "⌕", page == "search") { openPage("search") }
                    DemoDrawerItem("Appearance & settings", "⚙", page == "settings") { openPage("settings") }
                    DemoDrawerItem("Authentication screens", "♙", page == "auth") { authStep = 0; openPage("auth") }
                    Spacer(Modifier.weight(1f))
                    Divider()
                    Text(
                        "All preview content is bundled in the app. No network request or Telegram account is needed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = onConnectTelegram, modifier = Modifier.fillMaxWidth()) {
                        Text("Connect a Telegram account")
                    }
                }
            }
        }
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                DemoTopBar(
                    title = when (page) {
                        "archive" -> "Archived chats"
                        "search" -> "Search"
                        "settings" -> "Settings"
                        "auth" -> "Sign in"
                        "chat" -> selectedChat.name
                        else -> "BirGram"
                    },
                    showBack = page != "chats",
                    showMenu = page == "chats",
                    showSearch = page == "chats",
                    onBack = { if (page == "chat") page = "chats" else page = "chats" },
                    onMenu = { scope.launch { drawerState.open() } },
                    onSearch = { searchText = ""; page = "search" }
                )
            }
        ) { padding ->
            when (page) {
                "chats", "archive", "search" -> {
                    Column(Modifier.fillMaxSize().padding(padding)) {
                        if (page == "chats") {
                            OfflineBadge()
                        }
                        if (page == "search") {
                            TextField(
                                value = searchText,
                                onValueChange = { searchText = it },
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                placeholder = { Text("Search chats") },
                                singleLine = true,
                                shape = RoundedCornerShape(24.dp)
                            )
                        }
                        if (visibleChats.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(if (page == "archive") "No archived chats" else "No matching chats", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            LazyColumn(Modifier.fillMaxSize()) {
                                items(visibleChats, key = { it.id }) { chat ->
                                    DemoChatRow(chat) {
                                        selectedChatId = chat.id
                                        page = "chat"
                                    }
                                }
                            }
                        }
                    }
                }
                "chat" -> {
                    Column(Modifier.fillMaxSize().padding(padding)) {
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            val listState = rememberLazyListState()
                            LaunchedEffect(messages.size) {
                                if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
                            }
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                item {
                                    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                                        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                            Text("Today", modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp), style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                                items(messages) { item -> DemoMessageBubble(item) }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).navigationBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box {
                                TextButton(onClick = { attachmentMenu = true }) { Text("＋", fontSize = 25.sp) }
                                DropdownMenu(expanded = attachmentMenu, onDismissRequest = { attachmentMenu = false }) {
                                    DropdownMenuItem(text = { Text("Photo preview") }, onClick = {
                                        messages.add(DemoMessage("Photo preview • offline sample", true, "Now", "photo")); attachmentMenu = false
                                    })
                                    DropdownMenuItem(text = { Text("Voice message preview") }, onClick = {
                                        messages.add(DemoMessage("Voice message • 0:18", true, "Now", "voice")); attachmentMenu = false
                                    })
                                    DropdownMenuItem(text = { Text("Document preview") }, onClick = {
                                        messages.add(DemoMessage("BirGram-notes.pdf", true, "Now", "document")); attachmentMenu = false
                                    })
                                    DropdownMenuItem(text = { Text("Sticker preview") }, onClick = {
                                        messages.add(DemoMessage("Sticker", true, "Now", "sticker")); attachmentMenu = false
                                    })
                                }
                            }
                            TextField(
                                value = messageText,
                                onValueChange = { messageText = it },
                                modifier = Modifier.weight(1f),
                                placeholder = { Text("Message", fontSize = 14.sp) },
                                maxLines = 4,
                                shape = RoundedCornerShape(24.dp),
                                colors = TextFieldDefaults.colors(
                                    unfocusedIndicatorColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent
                                )
                            )
                            TextButton(onClick = {
                                if (messageText.isNotBlank()) {
                                    messages.add(DemoMessage(messageText.trim(), true, "Now"))
                                    messageText = ""
                                }
                            }) { Text("➤", color = MaterialTheme.colorScheme.primary, fontSize = 22.sp) }
                        }
                    }
                }
                "settings" -> {
                    Column(Modifier.fillMaxSize().padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("Appearance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Dark theme", style = MaterialTheme.typography.bodyLarge)
                                    Text("Saved locally on this device", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(checked = isDarkTheme, onCheckedChange = onThemeChange)
                            }
                        }
                        Text("Account", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Telegram connection", fontWeight = FontWeight.SemiBold)
                                Text("The demo uses local sample data. Your Telegram account is not connected.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Button(onClick = onConnectTelegram, modifier = Modifier.fillMaxWidth()) { Text("Connect Telegram") }
                            }
                        }
                        Text("BirGram • Offline demo build", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                    }
                }
                "auth" -> {
                    Column(Modifier.fillMaxSize().padding(padding).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(
                            when (authStep) { 0 -> "Your phone number"; 1 -> "Verification code"; else -> "Two-step verification" },
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            when (authStep) {
                                0 -> "Enter your phone number to preview the login screen."
                                1 -> "Enter the sample code to see the next authentication state."
                                else -> "This preview shows the optional cloud-password step."
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        when (authStep) {
                            0 -> TextField(phone, { phone = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Phone number") }, placeholder = { Text("+1 555 010 2040") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
                            1 -> TextField(code, { code = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Verification code") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                            else -> TextField(password, { password = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Password") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), singleLine = true)
                        }
                        Button(
                            onClick = {
                                if (authStep < 2) authStep++ else { authStep = 0; page = "chats" }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (authStep == 2) "Finish preview" else "Continue") }
                        TextButton(onClick = { authStep = (authStep - 1).coerceAtLeast(0) }) { Text("Back") }
                        Text("Demo only — no phone number, code, or password is sent anywhere.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun DemoTopBar(
    title: String,
    showBack: Boolean,
    showMenu: Boolean,
    showSearch: Boolean,
    onBack: () -> Unit,
    onMenu: () -> Unit,
    onSearch: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).statusBarsPadding().height(56.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = if (showBack) onBack else onMenu) {
            Text(if (showBack) "‹" else "☰", fontSize = 25.sp, color = MaterialTheme.colorScheme.onSurface)
        }
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (showSearch) TextButton(onClick = onSearch) { Text("⌕", fontSize = 27.sp) }
        if (showMenu) {
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Text("DEMO", modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun OfflineBadge() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center
    ) {
        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(20.dp)) {
            Text("●  OFFLINE DEMO  •  Sample data", modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

@Composable
private fun DemoDrawerItem(label: String, icon: String, selected: Boolean, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = { Text(label) },
        selected = selected,
        onClick = onClick,
        icon = { Text(icon, fontSize = 19.sp) }
    )
}

@Composable
private fun DemoChatRow(chat: DemoChat, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            DemoAvatar(chat.initials, chat.color, 54.dp)
            if (chat.online) {
                Box(Modifier.size(13.dp).align(Alignment.BottomEnd).background(Color(0xFF36C76C), CircleShape).padding(2.dp).background(MaterialTheme.colorScheme.surface, CircleShape))
            }
        }
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(chat.name, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(chat.time, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(chat.preview, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (chat.unread > 0) {
                    Surface(color = MaterialTheme.colorScheme.primary, shape = CircleShape) {
                        Text(chat.unread.toString(), modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp), color = Color.White, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
    Divider(modifier = Modifier.padding(start = 82.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
}

@Composable
private fun DemoAvatar(initials: String, color: Color, size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).background(color, CircleShape), contentAlignment = Alignment.Center) {
        Text(initials, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value / 2.8f).sp)
    }
}

@Composable
private fun DemoMessageBubble(message: DemoMessage) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.outgoing) Arrangement.End else Arrangement.Start
    ) {
        Card(
            modifier = Modifier.widthInDemo(),
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (message.outgoing) 18.dp else 4.dp,
                bottomEnd = if (message.outgoing) 4.dp else 18.dp
            ),
            colors = CardDefaults.cardColors(
                containerColor = if (message.outgoing) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
            )
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                when (message.kind) {
                    "photo" -> {
                        Box(Modifier.fillMaxWidth().height(150.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                            Text("▧  PHOTO PREVIEW", color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                        }
                        Text(message.text, style = MaterialTheme.typography.bodySmall)
                    }
                    "voice" -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("▶", fontSize = 22.sp, color = MaterialTheme.colorScheme.primary)
                        Column(Modifier.padding(start = 10.dp)) {
                            Text("Voice message", fontWeight = FontWeight.SemiBold)
                            Text("━━━━━━●━━━━  0:18", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    "document" -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)) {
                            Text("PDF", modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                        Column(Modifier.padding(start = 10.dp)) {
                            Text(message.text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Document • sample file", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    "sticker" -> Text("👋", fontSize = 54.sp)
                    else -> Text(message.text, style = MaterialTheme.typography.bodyMedium)
                }
                Text(message.time, modifier = Modifier.align(Alignment.End), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun Modifier.widthInDemo(): Modifier = this.then(
    Modifier.width(280.dp)
)
