package com.smartattendance.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.smartattendance.app.R
import com.smartattendance.app.domain.FaceMatcher
import com.smartattendance.app.domain.toFaceVector
import com.smartattendance.app.ui.components.SecondaryButton
import com.smartattendance.app.ui.theme.GreenPrimary
import kotlinx.coroutines.launch

/**
 * Face enrollment box: captures one clear front-camera selfie, computes the
 * on-device face template ([FaceMatcher.featureVector]) and saves it through
 * [onSaveVector]. Only the numeric template is stored — never the photo.
 *
 * Used in two places: the admin staff editor (enroll any employee) and the
 * employee Profile screen (enroll yourself). If no face is found in the
 * captured photo, an error is shown and the camera stays open for a retake;
 * an empty or bad vector is never saved.
 */
@Composable
fun FaceEnrollBox(
    enrolled: Boolean,
    onSaveVector: (List<Float>, (Boolean) -> Unit) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var capturing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var enrolledNow by remember { mutableStateOf(enrolled) }
    var messageRes by remember { mutableStateOf<Int?>(null) }
    var messageIsError by remember { mutableStateOf(false) }
    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraGranted = granted
        if (granted) {
            messageRes = null
            capturing = true
        } else {
            messageRes = R.string.face_camera_needed
            messageIsError = true
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(
                if (enrolledNow) R.string.face_enrolled else R.string.face_not_enrolled
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = if (enrolledNow) GreenPrimary
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
        messageRes?.let {
            Text(
                stringResource(it),
                color = if (messageIsError) MaterialTheme.colorScheme.error else GreenPrimary,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        if (capturing) {
            Text(
                stringResource(R.string.face_enroll_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (busy) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        color = GreenPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.face_enroll_saving),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                SelfieCapture(onCaptured = { file ->
                    busy = true
                    scope.launch {
                        val bitmap = BitmapFactory.decodeFile(file.absolutePath)
                        val vec = bitmap?.let {
                            runCatching { FaceMatcher.featureVector(context, it) }.getOrNull()
                        }
                        if (vec == null) {
                            // No face in the photo — stay on the camera for a retake.
                            messageRes = R.string.face_no_face
                            messageIsError = true
                            busy = false
                        } else {
                            onSaveVector(vec.toFaceVector()) { ok ->
                                busy = false
                                capturing = false
                                if (ok) {
                                    enrolledNow = true
                                    messageRes = R.string.face_enrolled
                                    messageIsError = false
                                } else {
                                    messageRes = R.string.face_enroll_failed
                                    messageIsError = true
                                }
                            }
                        }
                    }
                })
                Spacer(Modifier.height(8.dp))
                SecondaryButton(
                    text = stringResource(R.string.cancel),
                    onClick = { capturing = false }
                )
            }
        } else {
            SecondaryButton(
                text = stringResource(R.string.face_set_photo),
                onClick = {
                    messageRes = null
                    if (cameraGranted) capturing = true
                    else permissionLauncher.launch(Manifest.permission.CAMERA)
                }
            )
        }
    }
}
