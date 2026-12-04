package com.smartattendance.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.smartattendance.app.R
import com.smartattendance.app.data.Employee
import com.smartattendance.app.data.OrgSettings
import com.smartattendance.app.data.PunchType
import com.smartattendance.app.data.Shift
import com.smartattendance.app.data.UserProfile
import com.smartattendance.app.domain.FaceCheckResult
import com.smartattendance.app.domain.formatDistance
import com.smartattendance.app.ui.PunchUiState
import com.smartattendance.app.ui.PunchViewModel
import com.smartattendance.app.ui.components.LoadingBox
import com.smartattendance.app.ui.components.PrimaryButton
import com.smartattendance.app.ui.components.SecondaryButton
import com.smartattendance.app.ui.theme.GreenPrimary
import com.smartattendance.app.ui.theme.OrangePrimary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL

/**
 * Punch flow: permissions -> GPS + geofence -> front-camera selfie ->
 * on-device face check -> confirm. A punch outside the geofence is
 * blocked; a face that does not match is flagged, never silently blocked.
 */
@Composable
fun PunchScreen(
    punchVm: PunchViewModel,
    profile: UserProfile,
    employee: Employee,
    settings: OrgSettings,
    shift: Shift?,
    type: PunchType,
    onDone: () -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    val state by punchVm.state.collectAsState()

    // Enrolled profile photo, for the on-device face comparison.
    var enrolledBitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(employee.photoUrl) {
        enrolledBitmap = loadEnrolledPhoto(employee.photoUrl)
    }

    var permissionsGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        permissionsGranted = result.values.all { it }
    }

    LaunchedEffect(Unit) {
        if (!permissionsGranted) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.CAMERA,
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        } else {
            punchVm.start(context, settings)
        }
    }
    LaunchedEffect(permissionsGranted) {
        if (permissionsGranted) punchVm.start(context, settings)
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            if (type == PunchType.IN) stringResource(R.string.check_in)
            else stringResource(R.string.check_out),
            style = MaterialTheme.typography.headlineMedium,
            color = GreenPrimary
        )
        Spacer(Modifier.height(8.dp))

        when (val s = state) {
            is PunchUiState.Idle, is PunchUiState.GettingLocation -> {
                LoadingBox(stringResource(R.string.getting_location))
            }
            is PunchUiState.Error -> {
                Text(
                    stringResource(R.string.location_unavailable),
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(16.dp))
                SecondaryButton(text = stringResource(R.string.cancel), onClick = onCancel)
            }
            is PunchUiState.ReadyToCapture -> {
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
                    SecondaryButton(text = stringResource(R.string.cancel), onClick = onCancel)
                } else {
                    Text(
                        stringResource(R.string.inside_geofence, formatDistance(s.distanceFromOfficeM)),
                        color = GreenPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.take_selfie),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        stringResource(R.string.selfie_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(12.dp))
                    SelfieCapture(
                        onCaptured = { file ->
                            punchVm.onSelfieCaptured(
                                context = context,
                                file = file,
                                lat = s.lat,
                                lng = s.lng,
                                distance = s.distanceFromOfficeM,
                                inside = s.inside,
                                enrolledPhotoBitmap = enrolledBitmap
                            )
                        }
                    )
                    Spacer(Modifier.height(12.dp))
                    SecondaryButton(text = stringResource(R.string.cancel), onClick = onCancel)
                }
            }
            is PunchUiState.Captured -> {
                FaceResultView(s.face)
                Spacer(Modifier.height(16.dp))
                val canConfirm = s.face !is FaceCheckResult.NoFace
                PrimaryButton(
                    text = stringResource(R.string.confirm_punch),
                    enabled = canConfirm && s.inside,
                    onClick = {
                        punchVm.confirmPunch(
                            context = context,
                            profile = profile,
                            employee = employee,
                            settings = settings,
                            shift = shift,
                            type = type,
                            selfieFile = s.selfieFile,
                            lat = s.lat,
                            lng = s.lng,
                            distance = s.distanceFromOfficeM,
                            face = s.face
                        )
                    }
                )
                Spacer(Modifier.height(8.dp))
                SecondaryButton(
                    text = stringResource(R.string.retake),
                    onClick = { punchVm.start(context, settings) }
                )
            }
            is PunchUiState.Saving -> {
                LoadingBox(stringResource(R.string.loading))
            }
            is PunchUiState.Done -> {
                Text(
                    if (s.offline) stringResource(R.string.punch_saved_offline)
                    else stringResource(
                        R.string.punch_saved,
                        com.smartattendance.app.util.formatTime(System.currentTimeMillis())
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(16.dp))
                PrimaryButton(text = stringResource(R.string.home), onClick = {
                    punchVm.reset()
                    onDone()
                })
            }
        }
    }
}

@Composable
private fun FaceResultView(face: FaceCheckResult) {
    when (face) {
        is FaceCheckResult.Matched -> Text(
            stringResource(R.string.face_matched),
            color = GreenPrimary,
            style = MaterialTheme.typography.titleMedium
        )
        is FaceCheckResult.NotMatched -> Text(
            stringResource(R.string.face_not_matched),
            color = OrangePrimary,
            textAlign = TextAlign.Center
        )
        is FaceCheckResult.NoFace -> Text(
            stringResource(R.string.no_face_detected),
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center
        )
        is FaceCheckResult.NoEnrolledPhoto -> Text(
            stringResource(R.string.gps_verified),
            color = GreenPrimary
        )
        is FaceCheckResult.Error -> Text(
            stringResource(R.string.gps_verified),
            color = GreenPrimary
        )
    }
}

/** CameraX front-camera preview + capture button. */
@Composable
private fun SelfieCapture(onCaptured: (File) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }
    var cameraReady by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val provider = withContext(Dispatchers.IO) {
            ProcessCameraProvider.getInstance(context).get()
        }
        val preview = Preview.Builder().build().also {
            it.setSurfaceProvider(previewView.surfaceProvider)
        }
        runCatching {
            provider.unbindAll()
            provider.bindToLifecycle(
                lifecycleOwner,
                CameraSelector.DEFAULT_FRONT_CAMERA,
                preview,
                imageCapture
            )
            cameraReady = true
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = Modifier.fillMaxWidth().height(420.dp)
    )
    Spacer(Modifier.height(12.dp))
    PrimaryButton(
        text = stringResource(R.string.capture),
        enabled = cameraReady,
        onClick = {
            val file = File(context.cacheDir, "selfie_${System.currentTimeMillis()}.jpg")
            val output = ImageCapture.OutputFileOptions.Builder(file).build()
            imageCapture.takePicture(
                output,
                ContextCompat.getMainExecutor(context),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                        onCaptured(file)
                    }

                    override fun onError(exception: ImageCaptureException) {
                        // Keep the screen usable; user can retry.
                    }
                }
            )
        }
    )
}

/** Load the enrolled profile photo as a Bitmap for the on-device face check. */
suspend fun loadEnrolledPhoto(photoUrl: String): Bitmap? = withContext(Dispatchers.IO) {
    if (photoUrl.isBlank()) return@withContext null
    runCatching {
        URL(photoUrl).openStream().use { BitmapFactory.decodeStream(it) }
    }.getOrNull()
}
