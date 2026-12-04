package com.smartattendance.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.smartattendance.app.BuildConfig
import com.smartattendance.app.R
import com.smartattendance.app.data.Employee
import com.smartattendance.app.data.FirebaseRepo
import com.smartattendance.app.data.NotificationItem
import com.smartattendance.app.data.UserProfile
import com.smartattendance.app.ui.SessionViewModel
import com.smartattendance.app.ui.components.LabelValue
import com.smartattendance.app.ui.components.PrimaryButton
import com.smartattendance.app.ui.components.SectionCard
import com.smartattendance.app.ui.components.SecondaryButton
import com.smartattendance.app.ui.theme.GreenPrimary
import com.smartattendance.app.util.formatDate
import com.smartattendance.app.util.formatTime

/** Profile + change password + language + sign out + delete account. */
@Composable
fun ProfileScreen(
    session: SessionViewModel,
    repo: FirebaseRepo,
    profile: UserProfile,
    employee: Employee,
    onSignedOut: () -> Unit
) {
    val language by session.language.collectAsState()
    var showChangePassword by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            stringResource(R.string.profile),
            style = MaterialTheme.typography.headlineMedium,
            color = GreenPrimary
        )
        SectionCard(title = employee.name) {
            LabelValue(stringResource(R.string.employee_id), employee.employeeId)
            LabelValue(stringResource(R.string.designation), employee.designation.ifBlank { "-" })
            LabelValue(stringResource(R.string.department), employee.department.ifBlank { "-" })
            LabelValue(stringResource(R.string.email), employee.email)
            LabelValue(stringResource(R.string.phone), employee.phone.ifBlank { "-" })
            LabelValue(stringResource(R.string.role), if (profile.role.name == "ADMIN") stringResource(R.string.admin) else stringResource(R.string.employee))
        }
        SectionCard(title = stringResource(R.string.leave_balance)) {
            LabelValue(stringResource(R.string.annual), stringResource(R.string.days_left, "${employee.annualLeaveBalance}"))
            LabelValue(stringResource(R.string.sick), stringResource(R.string.days_left, "${employee.sickLeaveBalance}"))
            LabelValue(stringResource(R.string.casual), stringResource(R.string.days_left, "${employee.casualLeaveBalance}"))
        }
        SectionCard(title = stringResource(R.string.face_title)) {
            // Self-enrollment for auto face-scan: one front-camera selfie,
            // the numeric template is saved on your own record. Only the
            // template is stored — never the photo.
            FaceEnrollBox(
                enrolled = employee.faceVector.isNotEmpty(),
                onSaveVector = { vector, done ->
                    kotlinx.coroutines.MainScope().launch {
                        val ok = runCatching {
                            repo.saveFaceVector(profile.orgId, profile.uid, vector)
                        }.isSuccess
                        if (ok) session.refresh()
                        done(ok)
                    }
                }
            )
        }
        SectionCard(title = stringResource(R.string.language)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                androidx.compose.material3.OutlinedButton(
                    onClick = { session.setLanguage("en") },
                    modifier = Modifier.weight(1f).height(52.dp),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                        containerColor = if (language == "en") GreenPrimary.copy(alpha = 0.15f)
                        else MaterialTheme.colorScheme.surface
                    )
                ) {
                    Text(
                        stringResource(R.string.english),
                        color = if (language == "en") GreenPrimary else MaterialTheme.colorScheme.onSurface,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                    )
                }
                androidx.compose.material3.OutlinedButton(
                    onClick = { session.setLanguage("ur") },
                    modifier = Modifier.weight(1f).height(52.dp),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                        containerColor = if (language == "ur") GreenPrimary.copy(alpha = 0.15f)
                        else MaterialTheme.colorScheme.surface
                    )
                ) {
                    Text(
                        stringResource(R.string.urdu),
                        color = if (language == "ur") GreenPrimary else MaterialTheme.colorScheme.onSurface,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                    )
                }
            }
        }
        SectionCard(title = stringResource(R.string.settings)) {
            SecondaryButton(
                text = stringResource(R.string.change_password),
                onClick = { showChangePassword = true }
            )
            Spacer(Modifier.height(8.dp))
            SecondaryButton(
                text = stringResource(R.string.sign_out),
                onClick = {
                    session.signOut()
                    onSignedOut()
                }
            )
            Spacer(Modifier.height(8.dp))
            SecondaryButton(
                text = stringResource(R.string.delete_account),
                onClick = { showDeleteConfirm = true }
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (showChangePassword) {
        ChangePasswordDialog(repo = repo, onClose = { showChangePassword = false })
    }
    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.delete_account)) },
            text = {
                Column {
                    Text(stringResource(R.string.delete_account_confirm))
                    deleteError?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    kotlinx.coroutines.MainScope().launch {
                        runCatching {
                            repo.deleteMyAccount(profile)
                            session.signOut()
                            onSignedOut()
                        }.onFailure {
                            deleteError = it.message ?: ""
                        }
                    }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun ChangePasswordDialog(repo: FirebaseRepo, onClose: () -> Unit) {
    val context = LocalContext.current
    var current by remember { mutableStateOf("") }
    var newPass by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.change_password)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = current,
                    onValueChange = { current = it },
                    label = { Text(stringResource(R.string.current_password)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newPass,
                    onValueChange = { newPass = it },
                    label = { Text(stringResource(R.string.new_password)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = { Text(stringResource(R.string.confirm_new_password)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    when {
                        newPass != confirm -> message = context.getString(R.string.password_mismatch)
                        newPass.length < 6 -> message = context.getString(R.string.password_too_short)
                        else -> {
                            busy = true
                            kotlinx.coroutines.MainScope().launch {
                                runCatching { repo.changePassword(current, newPass) }
                                    .onSuccess { onClose() }
                                    .onFailure { message = it.message }
                                busy = false
                            }
                        }
                    }
                }
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) }
        }
    )
}

/** In-app notifications (late alerts, approval results). */
@Composable
fun NotificationsScreen(repo: FirebaseRepo, profile: UserProfile) {
    var items by remember { mutableStateOf<List<NotificationItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(profile.uid) {
        items = runCatching {
            repo.loadNotifications(profile.orgId, profile.uid)
        }.getOrDefault(emptyList())
        loading = false
        runCatching { repo.markNotificationsRead(profile.orgId, items) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            stringResource(R.string.notifications),
            style = MaterialTheme.typography.headlineMedium,
            color = GreenPrimary
        )
        if (loading) {
            Text(stringResource(R.string.loading))
        } else if (items.isEmpty()) {
            Text(stringResource(R.string.no_notifications))
        } else {
            items.forEach { item ->
                SectionCard(title = item.title) {
                    Text(item.body, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${formatDate(item.timestampMs)} ${formatTime(item.timestampMs)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
