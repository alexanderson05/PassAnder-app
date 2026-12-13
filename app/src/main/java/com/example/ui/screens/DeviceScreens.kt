package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.crypto.QrPairingRequest
import com.example.data.repository.ActiveQrPairingSession
import com.example.domain.model.DeviceInfo
import com.example.ui.components.EmeraldPrimaryButton
import com.example.ui.components.GlassMetallicCard
import com.example.ui.components.PassAnderAtmosphereBackground
import com.example.ui.components.PassAnderIcons
import com.example.ui.components.PassAnderTopBar
import com.example.ui.components.StatusPill
import com.example.util.QrCodeRenderer
import com.google.zxing.BinaryBitmap
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.Executors

@Composable
fun DevicesScreen(
    devices: List<DeviceInfo>,
    isOfflineOnly: Boolean,
    isBusy: Boolean,
    errorMessage: String?,
    onBack: (() -> Unit)?,
    onRefresh: () -> Unit,
    onRevokeDevice: (String) -> Unit,
    onRemoveDevice: (String) -> Unit,
    onAuthorizeViaQr: () -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) { onRefresh() }
    var pendingRemoval by remember { mutableStateOf<DeviceInfo?>(null) }

    PassAnderAtmosphereBackground(modifier = modifier) {
        Column(modifier = Modifier.fillMaxSize()) {
            PassAnderTopBar(
                title = stringResource(R.string.devices_title),
                onBack = onBack,
                actions = {
                    if (!isOfflineOnly) {
                        IconButton(onClick = onRefresh, enabled = !isBusy) {
                            Icon(Icons.Filled.Refresh, contentDescription = null)
                        }
                    }
                }
            )
            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
                )
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("devices_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!isOfflineOnly) {
                    item {
                        EmeraldPrimaryButton(
                            text = stringResource(R.string.action_authorize_via_qr),
                            icon = PassAnderIcons.QrCodeScanner,
                            onClick = onAuthorizeViaQr,
                            enabled = !isBusy,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "devices_authorize_qr_button"
                        )
                    }
                }

                if (devices.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.device_list_empty),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp)
                        )
                    }
                }

                items(devices, key = { it.id }) { device ->
                    var menuExpanded by remember(device.id) { mutableStateOf(false) }
                    var detailsExpanded by remember(device.id) { mutableStateOf(false) }
                    val accessRevoked = device.isRevoked || !device.isAuthorized
                    val canRemoveDevice = device.isRevoked && !device.isAuthorized
                    val canRevokeDevice = device.isAuthorized && !device.isRevoked
                    val accessColor = if (accessRevoked) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                    GlassMetallicCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("device_item_${device.id}"),
                        accentColor = if (accessRevoked) {
                            MaterialTheme.colorScheme.error
                        } else if (device.isCurrentDevice) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            null
                        },
                        padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = device.deviceName,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.device_platform_android),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (device.isCurrentDevice) {
                                        StatusPill(
                                            text = stringResource(R.string.device_current_badge),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }

                            if (!device.isCurrentDevice && !isOfflineOnly && (canRemoveDevice || canRevokeDevice)) {
                                Box {
                                    IconButton(
                                        onClick = { menuExpanded = true },
                                        enabled = !isBusy,
                                        modifier = Modifier
                                            .size(40.dp)
                                            .testTag("device_menu_${device.id}")
                                    ) {
                                        Icon(
                                            Icons.Filled.MoreVert,
                                            contentDescription = stringResource(R.string.device_actions)
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = menuExpanded,
                                        onDismissRequest = { menuExpanded = false }
                                    ) {
                                        if (canRemoveDevice) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.action_remove_device)) },
                                                enabled = !isBusy,
                                                onClick = {
                                                    menuExpanded = false
                                                    pendingRemoval = device
                                                },
                                                modifier = Modifier.testTag("remove_device_${device.id}")
                                            )
                                        } else {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.action_revoke_device)) },
                                                enabled = !isBusy,
                                                onClick = {
                                                    menuExpanded = false
                                                    onRevokeDevice(device.id)
                                                },
                                                modifier = Modifier.testTag("revoke_device_${device.id}")
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val lastActive = device.lastSyncAt?.let {
                                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it))
                            } ?: stringResource(R.string.device_never_active)
                            Text(
                                text = stringResource(R.string.device_last_active, lastActive),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            StatusPill(
                                text = if (accessRevoked) {
                                    stringResource(R.string.device_revoked_badge)
                                } else {
                                    stringResource(R.string.device_access_active)
                                },
                                color = accessColor
                            )
                        }

                        TextButton(
                            onClick = { detailsExpanded = !detailsExpanded },
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .testTag("device_details_${device.id}")
                        ) {
                            Text(
                                stringResource(
                                    if (detailsExpanded) R.string.device_hide_details else R.string.device_details
                                ),
                                style = MaterialTheme.typography.labelSmall
                            )
                            Icon(
                                imageVector = PassAnderIcons.ChevronRight,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp).rotate(if (detailsExpanded) -90f else 90f)
                            )
                        }

                        if (detailsExpanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 4.dp, top = 2.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    stringResource(R.string.device_model, device.deviceModel),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    stringResource(R.string.device_os_version, device.osVersion),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        pendingRemoval?.let { device ->
            AlertDialog(
                onDismissRequest = { pendingRemoval = null },
                title = { Text(stringResource(R.string.confirm_remove_device_title)) },
                text = { Text(stringResource(R.string.confirm_remove_device_message, device.deviceName)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            pendingRemoval = null
                            onRemoveDevice(device.id)
                        },
                        enabled = !isBusy,
                        modifier = Modifier.testTag("confirm_remove_device")
                    ) {
                        Text(stringResource(R.string.action_remove_device))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { pendingRemoval = null },
                        enabled = !isBusy,
                        modifier = Modifier.testTag("cancel_remove_device")
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }
    }
}

@Composable
fun QrPairShowScreen(
    activeSession: ActiveQrPairingSession?,
    isBusy: Boolean,
    statusMessage: String?,
    errorMessage: String?,
    onBack: () -> Unit,
    onStartSession: () -> Unit,
    onCheckStatus: () -> Unit
) {
    LaunchedEffect(Unit) {
        if (activeSession == null) onStartSession()
    }

    PassAnderAtmosphereBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PassAnderTopBar(title = stringResource(R.string.qr_show_title), onBack = onBack)

            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    stringResource(R.string.qr_show_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(18.dp))

                if (activeSession != null) {
                    val qrBitmap = remember(activeSession.qrUri) {
                        QrCodeRenderer.renderQrBitmap(activeSession.qrUri, 520)
                    }
                    Box(
                        modifier = Modifier
                            .size(240.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.White)
                            .padding(14.dp)
                    ) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = stringResource(R.string.qr_show_title),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Pairing ID: ${activeSession.request.pairingId}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(16.dp))
                    EmeraldPrimaryButton(
                        text = "Check Approval & Unlock",
                        icon = PassAnderIcons.QrCode2,
                        onClick = onCheckStatus,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "qr_poll_button"
                    )
                } else if (isBusy) {
                    CircularProgressIndicator()
                } else {
                    OutlinedButton(onClick = onStartSession) {
                        Text("Generate Ephemeral QR Session")
                    }
                }

                if (!statusMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(statusMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                if (!errorMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(errorMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
fun QrPairScanScreen(
    isBusy: Boolean,
    errorMessage: String?,
    onBack: () -> Unit,
    onParseQrUri: (String) -> Result<QrPairingRequest> = { Result.failure(IllegalArgumentException("Unsupported")) },
    onApproveQrUri: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var uriPayload by remember { mutableStateOf("") }
    var parsedPreview by remember { mutableStateOf<QrPairingRequest?>(null) }
    var parseError by remember { mutableStateOf<String?>(null) }

    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val qrReader = remember { QRCodeReader() }

    DisposableEffect(Unit) {
        onDispose {
            uriPayload = ""
            parsedPreview = null
            cameraExecutor.shutdown()
        }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCameraPermission = granted
    }

    PassAnderAtmosphereBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PassAnderTopBar(title = stringResource(R.string.qr_scan_title), onBack = onBack)

            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    stringResource(R.string.qr_scan_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (hasCameraPermission) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(240.dp)
                            .clip(RoundedCornerShape(20.dp))
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                val previewView = PreviewView(ctx)
                                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)

                                cameraProviderFuture.addListener({
                                    runCatching {
                                        val provider = cameraProviderFuture.get()
                                        val preview = Preview.Builder().build().also {
                                            it.surfaceProvider = previewView.surfaceProvider
                                        }
                                        val analysis = ImageAnalysis.Builder()
                                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                            .build()
                                            .also { imageAnalysis ->
                                                imageAnalysis.setAnalyzer(cameraExecutor) { imageProxy ->
                                                    try {
                                                        decodeQrFromImageProxy(qrReader, imageProxy)?.let { scanned ->
                                                            if (scanned.startsWith("passander://pair")) {
                                                                previewView.post {
                                                                    uriPayload = scanned
                                                                    parseError = null
                                                                }
                                                            }
                                                        }
                                                    } finally {
                                                        imageProxy.close()
                                                    }
                                                }
                                            }
                                        provider.unbindAll()
                                        provider.bindToLifecycle(
                                            lifecycleOwner,
                                            CameraSelector.DEFAULT_BACK_CAMERA,
                                            preview,
                                            analysis
                                        )
                                    }
                                }, ContextCompat.getMainExecutor(ctx))
                                previewView
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = { launcher.launch(Manifest.permission.CAMERA) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(PassAnderIcons.QrCodeScanner, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Enable Camera Scanner")
                    }
                }

                OutlinedTextField(
                    value = uriPayload,
                    onValueChange = { uriPayload = it; parseError = null },
                    label = { Text(stringResource(R.string.label_pairing_payload)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qr_scan_payload_input")
                )

                val displayError = parseError ?: errorMessage
                if (!displayError.isNullOrBlank()) {
                    Text(displayError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                } else {
                    EmeraldPrimaryButton(
                        text = stringResource(R.string.action_approve_pairing),
                        onClick = {
                            val parsed = onParseQrUri(uriPayload)
                            parsed.onSuccess { req ->
                                parsedPreview = req
                            }.onFailure { err ->
                                parseError = err.message ?: "Invalid or expired pairing QR"
                            }
                        },
                        enabled = uriPayload.contains("payload="),
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "qr_approve_button"
                    )
                }
            }
        }
    }

    parsedPreview?.let { req ->
        val expiresText = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM)
            .format(Date(req.expiresAtEpochMs))
        AlertDialog(
            onDismissRequest = { parsedPreview = null },
            title = { Text("Authorize Device Pairing?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Device: ${req.targetDeviceName}", style = MaterialTheme.typography.titleSmall)
                    Text("Device ID: ${req.targetDeviceId}", style = MaterialTheme.typography.bodySmall)
                    Text("Pairing ID: ${req.pairingId}", style = MaterialTheme.typography.bodySmall)
                    Text("Expires: $expiresText", style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Approving transfers an encrypted vault key sealed specifically for this device's ephemeral X25519 key.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val payload = uriPayload
                        parsedPreview = null
                        uriPayload = ""
                        onApproveQrUri(payload)
                    },
                    modifier = Modifier.testTag("qr_confirm_dialog_button")
                ) {
                    Text(stringResource(R.string.action_approve_pairing))
                }
            },
            dismissButton = {
                TextButton(onClick = { parsedPreview = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

private fun decodeQrFromImageProxy(reader: QRCodeReader, imageProxy: ImageProxy): String? {
    val plane = imageProxy.planes.firstOrNull() ?: return null
    val buffer = plane.buffer
    val data = ByteArray(buffer.remaining())
    buffer.get(data)
    val width = imageProxy.width
    val height = imageProxy.height
    return try {
        val source = PlanarYUVLuminanceSource(
            data,
            plane.rowStride.coerceAtLeast(width),
            height,
            0,
            0,
            width,
            height,
            false
        )
        val bitmap = BinaryBitmap(HybridBinarizer(source))
        reader.decode(bitmap).text
    } catch (_: Exception) {
        null
    } finally {
        reader.reset()
    }
}
