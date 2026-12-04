package com.smartattendance.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import com.smartattendance.app.R
import com.smartattendance.app.data.Employee
import com.smartattendance.app.data.LeaveRequest
import com.smartattendance.app.data.OrgSettings
import com.smartattendance.app.data.Punch
import com.smartattendance.app.data.Role
import com.smartattendance.app.data.Shift
import com.smartattendance.app.data.UserProfile
import com.smartattendance.app.data.VisitRequest
import com.smartattendance.app.ui.AdminViewModel
import com.smartattendance.app.ui.components.EmptyState
import com.smartattendance.app.ui.components.PrimaryButton
import com.smartattendance.app.ui.components.SecondaryButton
import com.smartattendance.app.ui.components.SectionCard
import com.smartattendance.app.ui.components.StatBox
import com.smartattendance.app.ui.theme.GreenPrimary
import com.smartattendance.app.ui.theme.OrangePrimary
import com.smartattendance.app.util.formatDuration
import com.smartattendance.app.util.formatMinutes
import com.smartattendance.app.util.formatTime

/** Admin Dashboard: today's overview, staff list, pending approvals. */
@Composable
fun AdminDashboardScreen(
    adminVm: AdminViewModel,
    profile: UserProfile,
    settings: OrgSettings,
    shifts: List<Shift>,
    onStaff: () -> Unit,
    onApprovals: () -> Unit,
    onAutoScan: () -> Unit
) {
    val overview by adminVm.overview.collectAsState()
    val pendingLeaves by adminVm.pendingLeaves.collectAsState()
    val pendingVisits by adminVm.pendingVisits.collectAsState()

    LaunchedEffect(profile.uid) { adminVm.loadAll(profile, settings, shifts) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            stringResource(R.string.admin_dashboard),
            style = MaterialTheme.typography.headlineMedium,
            color = GreenPrimary
        )
        // Auto face-scan kiosk: walk up to the camera, attendance is marked.
        SecondaryButton(
            text = stringResource(R.string.auto_scan),
            onClick = onAutoScan
        )
        SectionCard(title = stringResource(R.string.todays_overview)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatBox(stringResource(R.string.today_present), "${overview.present}", GreenPrimary, Modifier.weight(1f))
                StatBox(stringResource(R.string.absent), "${overview.absent}", MaterialTheme.colorScheme.error, Modifier.weight(1f))
                StatBox(stringResource(R.string.on_leave), "${overview.onLeave}", OrangePrimary, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatBox(stringResource(R.string.late), "${overview.late}", OrangePrimary, Modifier.weight(1f))
                StatBox(
                    stringResource(R.string.overtime_today),
                    formatDuration(overview.otMinutesToday),
                    MaterialTheme.colorScheme.onSurface,
                    Modifier.weight(1f)
                )
            }
        }

        SectionCard(
            title = stringResource(R.string.staff_list),
            action = {
                SecondaryButton(text = stringResource(R.string.see_all), onClick = onStaff, modifier = Modifier)
            }
        ) {
            if (overview.staffToday.isEmpty()) {
                EmptyState(stringResource(R.string.no_data_month))
            } else {
                overview.staffToday.take(5).forEach { (emp, punch) ->
                    StaffTodayRow(emp, punch)
                }
            }
        }

        SectionCard(
            title = stringResource(R.string.pending_approvals),
            action = {
                SecondaryButton(text = stringResource(R.string.see_all), onClick = onApprovals, modifier = Modifier)
            }
        ) {
            val total = pendingLeaves.size + pendingVisits.size
            if (total == 0) {
                EmptyState(stringResource(R.string.no_requests))
            } else {
                pendingLeaves.take(2).forEach { leave ->
                    ApprovalRow(
                        title = "${leave.employeeName} • ${stringResource(R.string.leave_request)} (${leave.type})",
                        detail = "${leave.fromDate} – ${leave.toDate}",
                        onApprove = { adminVm.reviewLeave(profile, leave, true) },
                        onReject = { adminVm.reviewLeave(profile, leave, false) }
                    )
                }
                pendingVisits.take(2).forEach { visit ->
                    ApprovalRow(
                        title = "${visit.employeeName} • ${stringResource(R.string.visit_request)}",
                        detail = "${visit.purpose} • ${visit.place} • ${visit.date}",
                        onApprove = { adminVm.reviewVisit(profile, visit, true) },
                        onReject = { adminVm.reviewVisit(profile, visit, false) }
                    )
                }
            }
        }
    }
}

@Composable
private fun StaffTodayRow(emp: Employee, punch: Punch?) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (emp.photoUrl.isNotBlank()) {
            AsyncImage(
                model = emp.photoUrl,
                contentDescription = null,
                modifier = Modifier.size(44.dp).clip(CircleShape)
            )
        } else {
            Icon(Icons.Filled.Person, contentDescription = null, tint = GreenPrimary, modifier = Modifier.size(44.dp))
        }
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            Text(emp.name, style = MaterialTheme.typography.titleMedium)
            Text(
                punch?.let { stringResource(R.string.checked_in, formatTime(it.timestampMs)) }
                    ?: stringResource(R.string.not_yet),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            when {
                punch == null -> stringResource(R.string.absent)
                else -> stringResource(R.string.present)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (punch == null) MaterialTheme.colorScheme.error else GreenPrimary
        )
    }
}

@Composable
fun ApprovalRow(
    title: String,
    detail: String,
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(text = stringResource(R.string.approve), onClick = onApprove, modifier = Modifier.weight(1f))
                SecondaryButton(text = stringResource(R.string.reject), onClick = onReject, modifier = Modifier.weight(1f))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Staff list + add/edit
// ---------------------------------------------------------------------------

@Composable
fun AdminStaffScreen(
    adminVm: AdminViewModel,
    profile: UserProfile,
    shifts: List<Shift>,
    onEdit: (Employee) -> Unit
) {
    val employees by adminVm.employees.collectAsState()
    var showAdd by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            stringResource(R.string.staff_list),
            style = MaterialTheme.typography.headlineMedium,
            color = GreenPrimary
        )
        PrimaryButton(
            text = stringResource(R.string.add_employee),
            onClick = { showAdd = true }
        )
        if (showAdd) {
            EmployeeForm(
                adminVm = adminVm,
                profile = profile,
                shifts = shifts,
                employee = null,
                onDone = { showAdd = false }
            )
        }
        employees.forEach { emp ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(emp.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (emp.active) stringResource(R.string.active) else stringResource(R.string.inactive),
                            color = if (emp.active) GreenPrimary else MaterialTheme.colorScheme.error
                        )
                    }
                    Text(
                        "${emp.employeeId} • ${emp.designation} • ${emp.department}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (emp.isDemo) {
                        Text(
                            stringResource(R.string.demo),
                            color = OrangePrimary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryButton(text = stringResource(R.string.edit), onClick = { onEdit(emp) }, modifier = Modifier.weight(1f))
                        SecondaryButton(
                            text = if (emp.active) stringResource(R.string.deactivate) else stringResource(R.string.activate),
                            onClick = { adminVm.setEmployeeActive(emp, !emp.active) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

/** Add (or edit) an employee. Adding creates the login account and shows
 *  the temporary password ONCE to the admin. */
@Composable
fun EmployeeForm(
    adminVm: AdminViewModel,
    profile: UserProfile,
    shifts: List<Shift>,
    employee: Employee?,
    onDone: () -> Unit
) {
    var name by remember { mutableStateOf(employee?.name ?: "") }
    var email by remember { mutableStateOf(employee?.email ?: "") }
    var phone by remember { mutableStateOf(employee?.phone ?: "") }
    var designation by remember { mutableStateOf(employee?.designation ?: "") }
    var department by remember { mutableStateOf(employee?.department ?: "") }
    var employeeId by remember { mutableStateOf(employee?.employeeId ?: "") }
    var shiftId by remember { mutableStateOf(employee?.shiftId ?: shifts.firstOrNull()?.id ?: "") }
    var isAdmin by remember { mutableStateOf(employee?.role == Role.ADMIN) }
    var busy by remember { mutableStateOf(false) }
    var tempCreds by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    SectionCard(title = if (employee == null) stringResource(R.string.add_employee) else employee.name) {
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.full_name)) }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text(stringResource(R.string.email)) }, modifier = Modifier.fillMaxWidth(), enabled = employee == null)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text(stringResource(R.string.phone)) }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = designation, onValueChange = { designation = it }, label = { Text(stringResource(R.string.designation)) }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = department, onValueChange = { department = it }, label = { Text(stringResource(R.string.department)) }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = employeeId, onValueChange = { employeeId = it }, label = { Text(stringResource(R.string.employee_id)) }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.shift), style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            shifts.forEach { shift ->
                SecondaryButton(
                    text = shift.name,
                    onClick = { shiftId = shift.id },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Checkbox(checked = isAdmin, onCheckedChange = { isAdmin = it })
            Text(stringResource(R.string.admin))
        }
        Spacer(Modifier.height(8.dp))
        if (employee == null) {
            // No account exists yet — the face can only be enrolled once
            // the staff member has a uid, i.e. by editing them afterwards.
            Text(
                stringResource(R.string.face_enroll_after_save),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            // Face enrollment for auto face-scan: front-camera selfie ->
            // on-device template -> saved on the employee record. No photo
            // is uploaded anywhere.
            FaceEnrollBox(
                enrolled = employee.faceVector.isNotEmpty(),
                onSaveVector = { vector, done ->
                    adminVm.saveFaceVector(employee, vector, done)
                }
            )
        }
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(8.dp))
        }
        tempCreds?.let {
            Text(it, color = GreenPrimary)
            Spacer(Modifier.height(8.dp))
            SecondaryButton(text = stringResource(R.string.done), onClick = onDone)
            Spacer(Modifier.height(8.dp))
        }
        PrimaryButton(
            text = stringResource(R.string.save),
            enabled = !busy && name.isNotBlank() && email.isNotBlank() && employeeId.isNotBlank(),
            onClick = {
                busy = true
                if (employee == null) {
                    // Create the Auth account via the repository (secondary app).
                    kotlinx.coroutines.MainScope().launch {
                        runCatching {
                            // NOTE: createEmployee is a suspend repo call; use the admin VM path.
                            // It is invoked here through a direct repo call in MainActivity scope.
                            adminVm.createEmployeeAccount(
                                profile = profile,
                                name = name,
                                email = email.trim(),
                                phone = phone,
                                designation = designation,
                                department = department,
                                shiftId = shiftId,
                                role = if (isAdmin) Role.ADMIN else Role.EMPLOYEE,
                                employeeId = employeeId
                            )
                        }.onSuccess { creds ->
                            tempCreds = "Login: ${creds.email} / ${creds.tempPassword}"
                            busy = false
                        }.onFailure {
                            error = it.message
                            busy = false
                        }
                    }
                } else {
                    adminVm.saveEmployee(
                        employee.copy(
                            name = name, phone = phone, designation = designation,
                            department = department, shiftId = shiftId,
                            role = if (isAdmin) Role.ADMIN else Role.EMPLOYEE,
                            employeeId = employeeId
                        )
                    ) { onDone() }
                }
            }
        )
    }
}

// ---------------------------------------------------------------------------
// Approvals
// ---------------------------------------------------------------------------

@Composable
fun AdminApprovalsScreen(adminVm: AdminViewModel, profile: UserProfile) {
    val leaves by adminVm.pendingLeaves.collectAsState()
    val visits by adminVm.pendingVisits.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            stringResource(R.string.pending_approvals),
            style = MaterialTheme.typography.headlineMedium,
            color = GreenPrimary
        )
        if (leaves.isEmpty() && visits.isEmpty()) {
            Text(stringResource(R.string.no_requests))
        }
        leaves.forEach { leave ->
            ApprovalRow(
                title = "${leave.employeeName} • ${stringResource(R.string.leave_request)} (${leave.type})",
                detail = "${leave.fromDate} – ${leave.toDate}\n${leave.reason}",
                onApprove = { adminVm.reviewLeave(profile, leave, true) },
                onReject = { adminVm.reviewLeave(profile, leave, false) }
            )
        }
        visits.forEach { visit ->
            ApprovalRow(
                title = "${visit.employeeName} • ${stringResource(R.string.visit_request)}",
                detail = "${visit.purpose} • ${visit.place} • ${visit.date} ${formatMinutes(visit.timeMinutes)}",
                onApprove = { adminVm.reviewVisit(profile, visit, true) },
                onReject = { adminVm.reviewVisit(profile, visit, false) }
            )
        }
    }
}
