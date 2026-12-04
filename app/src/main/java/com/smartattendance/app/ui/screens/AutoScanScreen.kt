package com.smartattendance.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import android.os.SystemClock
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.smartattendance.app.R
import com.smartattendance.app.data.OrgSettings
import com.smartattendance.app.data.Shift
import com.smartattendance.app.data.UserProfile
import com.smartattendance.app.domain.formatDistance
import com.smartattendance.app.ui.AutoScanResultKind
import com.smartattendance.app.ui.AutoScanUiState
import com.smartattendance.app.ui.AutoScanViewModel
import com.smartattendance.app.ui.components.LoadingBox
import com.smartattendance.app.ui.components.SecondaryButton
import com.smartattendance.app.ui.theme.GreenPrimary
import com.smartattendance.app.ui.theme.OrangePrimary
import com.smartattendance.app.util.formatTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Auto face-scan kiosk: the front camera stays on and attendance is marked
 * the moment an enrolled employee steps in front of it — entry on arrival,
 * exit on leaving. No buttons to tap.
 *
 * A cheap on-frame ML Kit detector gates frames (a face must be present);
 * the [AutoScanViewModel] then matches the frame against enrolled staff
 * photos with the same landmark matcher the manual punch uses, and saves
 * the punch through the same upload / offline-queue path.
 */
@Composable
fun AutoScanScreen(
    autoScanVm: AutoScanViewModel,
    profile: UserProfile,
    settings: OrgSettings,
    shifts: List<Shift>,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by autoScanVm.state.collectAsState()

    var permissionsGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var askedPermissions by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        permissionsGranted = result.values.all { it }
    }

    // Front camera preview + continuous face analysis.
    val previewView = remember { PreviewView(context) }
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var cameraReady by remember { mutableStateOf(false) }
    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    val lastAttemptMs = remember { AtomicLong(0L) }

    // Cheap on-frame face detector: only gates frames for the matcher.
    val faceDetector = remember {
        FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
                .build()
        )
    }

    val analyzer = remember {
        ImageAnalysis.Analyzer { proxy ->
            try {
                if (!autoScanVm.canAnalyze()) {
                    proxy.close()
                    return@Analyzer
                }
                // At most one match attempt every 1.5 s; the rest is preview only.
                val now = SystemClock.elapsedRealtime()
                if (now - lastAttemptMs.get() < 1500L) {
                    proxy.close()
                    return@Analyzer
                }
                lastAttemptMs.set(now)
                val mediaImage = proxy.image
                if (mediaImage == null) {
                    proxy.close()
                    return@Analyzer
                }
                val bitmap = imageProxyToBitmap(proxy)
                faceDetector.process(
                    InputImage.fromMediaImage(mediaImage, proxy.imageInfo.rotationDegrees)
                ).addOnSuccessListener { faces ->
                    if (faces.isNotEmpty() && bitmap != null) {
                        autoScanVm.onFaceFrame(context, bitmap)
                    } else {
                        bitmap?.recycle()
                    }
                }.addOnFailureListener {
                    bitmap?.recycle()
                }.addOnCompleteListener {
                    proxy.close()
                }
            } catch (_: Exception) {
                runCatching { proxy.close() }
            }
        }
    }

    val imageAnalysis = remember {
        ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setTargetResolution(Size(640, 480))
            .build()
            .also { it.setAnalyzer(analyzerExecutor, analyzer) }
    }

    LaunchedEffect(Unit) {
        if (!permissionsGranted) {
            askedPermissions = true
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.CAMERA,
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    LaunchedEffect(permissionsGranted) {
        if (permissionsGranted) {
            autoScanVm.start(context, profile, settings, shifts)
            val provider = withContext(Dispatchers.IO) {
                ProcessCameraProvider.getInstance(context).get()
            }
            cameraProvider = provider
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            runCatching {
                provider.unbindAll()
                provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_FRONT_CAMERA,
                    preview,
                    imageAnalysis
                )
                cameraReady = true
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { cameraProvider?.unbindAll() }
            analyzerExecutor.shutdown()
            runCatching { faceDetector.close() }
        }
    }

    // Big result card shows for a few seconds, then scanning resumes.
    val resultState = state as? AutoScanUiState.Result
    LaunchedEffect(resultState) {
        if (resultState != null) {
            delay(4000)
            autoScanVm.resume()
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            stringResource(R.string.auto_scan),
            style = MaterialTheme.typography.headlineMedium,
            color = GreenPrimary
        )
        Spacer(Modifier.height(8.dp))

        if (!permissionsGranted && askedPermissions) {
            Text(
                stringResource(R.string.camera_permission_needed),
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            SecondaryButton(text = stringResource(R.string.cancel), onClick = onDone)
        } else {
            when (val s = state) {
                is AutoScanUiState.Loading -> {
                    LoadingBox(stringResource(R.string.auto_scan_loading_staff))
                }
                is AutoScanUiState.GettingLocation -> {
                    LoadingBox(stringResource(R.string.getting_location))
                }
                is AutoScanUiState.Error -> {
                    Text(
                        stringResource(R.string.location_unavailable),
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(16.dp))
                    SecondaryButton(text = stringResource(R.string.cancel), onClick = onDone)
                }
                is AutoScanUiState.Scanning -> {
                    if (!s.inside) {
                        Text(
                            stringResource(
                                R.string.outside_geofence,
                                formatDistance(s.distanceFromOfficeM)
                            ),
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(16.dp))
                        SecondaryButton(text = stringResource(R.string.cancel), onClick = onDone)
                    } else {
                        Text(
                            stringResource(
                                R.string.inside_geofence,
                                formatDistance(s.distanceFromOfficeM)
                            ),
                            color = GreenPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.auto_scan_hint),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(12.dp))
                        if (cameraReady) {
                            AndroidView(
                                factory = { previewView },
                                modifier = Modifier.fillMaxWidth().height(420.dp)
                            )
                        } else {
                            LoadingBox(stringResource(R.string.loading))
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            stringResource(R.string.auto_scan_scanning),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(16.dp))
                        SecondaryButton(
                            text = stringResource(R.string.auto_scan_stop),
                            onClick = onDone
                        )
                    }
                }
                is AutoScanUiState.Result -> {
                    AutoScanResultCard(s)
                    Spacer(Modifier.height(16.dp))
                    SecondaryButton(
                        text = stringResource(R.string.auto_scan_stop),
                        onClick = onDone
                    )
                }
            }
        }
    }
}

/** Big result after a scan: name + Entry/Exit + time. */
@Composable
private fun AutoScanResultCard(result: AutoScanUiState.Result) {
    val name = result.employeeName ?: ""
    val time = formatTime(result.timeMs)
    val (text, color) = when (result.kind) {
        AutoScanResultKind.IN -> stringResource(
            R.string.auto_scan_marked_in, name, time
        ) to GreenPrimary
        AutoScanResultKind.OUT -> stringResource(
            R.string.auto_scan_marked_out, name, time
        ) to OrangePrimary
        AutoScanResultKind.ALREADY_DONE -> stringResource(
            R.string.auto_scan_already_done, name
        ) to MaterialTheme.colorScheme.onSurface
        AutoScanResultKind.COOLDOWN -> stringResource(
            R.string.auto_scan_cooldown, name
        ) to OrangePrimary
        AutoScanResultKind.NOT_RECOGNIZED -> stringResource(
            R.string.auto_scan_not_recognized
        ) to MaterialTheme.colorScheme.error
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = color.copy(alpha = 0.12f)
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text,
                style = MaterialTheme.typography.headlineSmall,
                color = color,
                textAlign = TextAlign.Center
            )
            if (result.offline) {
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.punch_saved_offline),
                    style = MaterialTheme.typography.bodyMedium,
                    color = OrangePrimary,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/** YUV_420_888 frame -> upright JPEG Bitmap, or null.
 *  Stride-aware: chroma planes are copied row by row with their own
 *  row/pixel strides, so colours stay correct on every device. */
private fun imageProxyToBitmap(proxy: ImageProxy): Bitmap? {
    val image = proxy.image ?: return null
    val width = image.width
    val height = image.height
    val yPlane = image.planes[0]
    val uPlane = image.planes[1]
    val vPlane = image.planes[2]
    val yBuffer = yPlane.buffer
    val uBuffer = uPlane.buffer
    val vBuffer = vPlane.buffer
    val nv21 = ByteArray(width * height * 3 / 2)
    // Luma plane, row by row (rowStride may exceed width).
    var pos = 0
    for (row in 0 until height) {
        yBuffer.position(row * yPlane.rowStride)
        yBuffer.get(nv21, pos, width)
        pos += width
    }
    // Chroma planes, interleaved V then U (NV21).
    val chromaHeight = height / 2
    val chromaWidth = width / 2
    val uvRowStride = uPlane.rowStride
    val uvPixelStride = uPlane.pixelStride
    for (row in 0 until chromaHeight) {
        var uPos = row * uvRowStride
        var vPos = row * uvRowStride
        for (col in 0 until chromaWidth) {
            nv21[pos++] = vBuffer.get(vPos)
            nv21[pos++] = uBuffer.get(uPos)
            uPos += uvPixelStride
            vPos += uvPixelStride
        }
    }
    val yuvImage = YuvImage(nv21, ImageFormat.NV21, width, height, null)
    val out = ByteArrayOutputStream()
    yuvImage.compressToJpeg(Rect(0, 0, width, height), 85, out)
    val bytes = out.toByteArray()
    var bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    val rotation = proxy.imageInfo.rotationDegrees
    if (rotation != 0) {
        val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
        bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
    return bitmap
}
