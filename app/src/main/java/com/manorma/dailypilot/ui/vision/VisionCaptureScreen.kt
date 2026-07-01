package com.manorma.dailypilot.ui.vision

import android.Manifest
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalPermissionsApi::class)
@Composable
fun VisionCaptureScreen(
    modifier: Modifier = Modifier,
    viewModel: VisionViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val cameraPermission = rememberPermissionState(Manifest.permission.CAMERA)
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("TaskBuddy") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                )
            )
        },
        floatingActionButton = {
            if (cameraPermission.status.isGranted) {
                FloatingActionButton(onClick = viewModel::captureAndProcess) {
                    Icon(Icons.Default.CameraAlt, contentDescription = "Capture photo")
                }
            }
        },
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            if (!cameraPermission.status.isGranted) {
                Card(modifier = Modifier.align(Alignment.Center).padding(24.dp)) {
                    Text(
                        "TaskBuddy needs camera access to turn photos of notes into tasks.",
                        modifier = Modifier.padding(16.dp),
                    )
                    Button(
                        onClick = { cameraPermission.launchPermissionRequest() },
                        modifier = Modifier.padding(16.dp),
                    ) { Text("Grant camera access") }
                }
            } else {
                val previewView = remember { PreviewView(context) }
                AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
                LaunchedEffect(Unit) {
                    viewModel.bindCamera(context, lifecycleOwner, previewView)
                }

                if (uiState.isCapturing || uiState.isProcessing) {
                    Card(modifier = Modifier.align(Alignment.Center).padding(24.dp)) {
                        Box(modifier = Modifier.padding(24.dp)) {
                            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        }
                    }
                }

                (uiState.resultMessage ?: uiState.errorMessage)?.let { message ->
                    Card(modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp)) {
                        Text(
                            text = message,
                            modifier = Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Button(onClick = viewModel::dismissResult, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Text("OK")
                        }
                    }
                }
            }
        }
    }
}
