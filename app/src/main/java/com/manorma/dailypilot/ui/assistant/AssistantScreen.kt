package com.manorma.dailypilot.ui.assistant

import android.Manifest
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalPermissionsApi::class)
@Composable
fun AssistantScreen(
    modifier: Modifier = Modifier,
    viewModel: AssistantViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    var typedText by remember { mutableStateOf("") }
    val micPermission = rememberPermissionState(Manifest.permission.RECORD_AUDIO)
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    // Auto-scroll to bottom when new items are added or partial transcript changes
    LaunchedEffect(uiState.conversationLog.size, uiState.partialTranscript, uiState.isProcessing) {
        if (uiState.conversationLog.isNotEmpty() || uiState.partialTranscript.isNotBlank() || uiState.isProcessing) {
            coroutineScope.launch {
                listState.animateScrollToItem(listState.layoutInfo.totalItemsCount)
            }
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("TaskBuddy") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                actions = {
                    IconButton(onClick = viewModel::clearConversation) {
                        Text("Clear", color = MaterialTheme.colorScheme.onPrimary)
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                if (!micPermission.status.isGranted) {
                    micPermission.launchPermissionRequest()
                } else if (uiState.isListening) {
                    viewModel.stopListening()
                } else {
                    viewModel.startListening()
                }
            }) {
                Icon(
                    if (uiState.isListening) Icons.Default.MicOff else Icons.Default.Mic,
                    contentDescription = if (uiState.isListening) "Stop listening" else "Start listening",
                )
            }
        },
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            if (!viewModel.isSpeechAvailable) {
                Text(
                    "Speech recognition isn't available on this device — you can still type below.",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.labelMedium,
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                state = listState,
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (uiState.conversationLog.isEmpty() && uiState.partialTranscript.isBlank()) {
                    item {
                        Text(
                            text = "Hi, I'm TaskBuddy. Tap the mic and tell me what you need — \"remind me to call the dentist tomorrow at 9am\" or \"what's still on my list today?\"",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }

                items(uiState.conversationLog, key = { it.hashCode() }) { entry ->
                    ConversationBubble(entry)
                }

                if (uiState.partialTranscript.isNotBlank()) {
                    item(key = "partial") {
                        ConversationBubble(
                            ConversationEntry(Speaker.USER, uiState.partialTranscript),
                            isPartial = true
                        )
                    }
                }

                if (uiState.isProcessing) {
                    item(key = "processing") {
                        Box(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp).align(Alignment.CenterStart)
                            )
                        }
                    }
                }
            }

            if (uiState.errorMessage != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = uiState.errorMessage!!,
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                LaunchedEffect(uiState.errorMessage) {
                    delay(5000)
                    viewModel.dismissError()
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = typedText,
                    onValueChange = { typedText = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Or type a command…") },
                    singleLine = true,
                )
                IconButton(onClick = {
                    if (typedText.isNotBlank()) {
                        viewModel.submitTypedText(typedText)
                        typedText = ""
                    }
                }) {
                    Icon(Icons.Default.Send, contentDescription = "Send")
                }
            }
        }
    }
}

@Composable
private fun ConversationBubble(entry: ConversationEntry, isPartial: Boolean = false) {
    val isUser = entry.speaker == Speaker.USER
    val rawText = entry.text.trim()
    
    // Show fallback if for some reason we have an empty non-partial message
    val textToShow = when {
        isPartial -> rawText + "…"
        rawText.isEmpty() -> "[Message empty]"
        else -> rawText
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        Card(
            modifier = Modifier
                .align(if (isUser) Alignment.CenterEnd else Alignment.CenterStart)
                .padding(vertical = 4.dp)
                .widthIn(max = 300.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isUser) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                }
            ),
        ) {
            Text(
                text = textToShow,
                modifier = Modifier.padding(12.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = if (isUser) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                }
            )
        }
    }
}
