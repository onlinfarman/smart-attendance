package com.smartattendance.app.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import com.smartattendance.app.R
import com.smartattendance.app.data.Employee
import com.smartattendance.app.data.LeaveRequest
import com.smartattendance.app.data.RequestStatus
import com.smartattendance.app.data.UserProfile
import com.smartattendance.app.data.VisitRequest
import com.smartattendance.app.ui.RequestsViewModel
import com.smartattendance.app.ui.components.PrimaryButton
import com.smartattendance.app.ui.components.SectionCard
import com.smartattendance.app.ui.components.StatusBadge
import com.smartattendance.app.ui.theme.GreenPrimary
import com.smartattendance.app.ui.theme.OrangePrimary
import com.smartattendance.app.util.formatMinutes
import java.time.LocalDate
import java.util.Calendar

/** Leave + Visit requests: apply new ones and track status. */
@Composable
fun RequestsScreen(
    reqVm: RequestsViewModel,
    profile: UserProfile,
    employee: Employee
) {
    val leaves by reqVm.leaves.collectAsState()
    val visits by reqVm.visits.collectAsState()
    var showLeaveForm by remember { mutableStateOf(false) }
    var showVisitForm by remember { mutableStateOf(false) }

    LaunchedEffect(profile.uid) { reqVm.load(profile) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            stringResource(R.string.requests),
            style = MaterialTheme.typography.headlineMedium,
            color = GreenPrimary
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryButton(
                text = stringResource(R.string.leave_request),
                onClick = { showLeaveForm = true; showVisitForm = false },
                modifier = Modifier.weight(1f)
            )
            PrimaryButton(
                text = stringResource(R.string.visit_request),
                onClick = { showVisitForm = true; showLeaveForm = false },
                modifier = Modifier.weight(1f)
            )
        }

        if (showLeaveForm) {
            LeaveForm(reqVm, profile, employee) { showLeaveForm = false }
        }
        if (showVisitForm) {
            VisitForm(reqVm, profile, employee) { showVisitForm = false }
        }

        SectionCard(title = stringResource(R.string.leave_visit_status)) {
            if (leaves.isEmpty() && visits.isEmpty()) {
                Text(stringResource(R.string.no_requests))
            } else {
                leaves.forEach { leave ->
                    RequestRow(
                        title = "${stringResource(R.string.leave_request)} • ${leave.type}",
                        detail = "${leave.fromDate} – ${leave.toDate}\n${leave.reason}",
                        status = leave.status
                    )
                }
                visits.forEach { visit ->
                    RequestRow(
                        title = "${stringResource(R.string.visit_request)} • ${visit.purpose}",
                        detail = "${visit.place} • ${visit.date} ${formatMinutes(visit.timeMinutes)}",
                        status = visit.status
                    )
                }
            }
        }
    }
}

@Composable
private fun RequestRow(title: String, detail: String, status: RequestStatus) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                StatusBadge(
                    text = when (status) {
                        RequestStatus.PENDING -> stringResource(R.string.pending)
                        RequestStatus.APPROVED -> stringResource(R.string.approved)
                        RequestStatus.REJECTED -> stringResource(R.string.rejected)
                    },
                    color = when (status) {
                        RequestStatus.PENDING -> OrangePrimary
                        RequestStatus.APPROVED -> GreenPrimary
                        RequestStatus.REJECTED -> MaterialTheme.colorScheme.error
                    }
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(detail, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun LeaveForm(
    reqVm: RequestsViewModel,
    profile: UserProfile,
    employee: Employee,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    var type by remember { mutableStateOf("Annual") }
    var from by remember { mutableStateOf(LocalDate.now()) }
    var to by remember { mutableStateOf(LocalDate.now()) }
    var reason by remember { mutableStateOf("") }
    val busy by reqVm.busy.collectAsState()

    SectionCard(title = stringResource(R.string.leave_request)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Annual", "Sick", "Casual").forEach { t ->
                OutlinedButton(
                    onClick = { type = t },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        when (t) {
                            "Sick" -> stringResource(R.string.sick)
                            "Casual" -> stringResource(R.string.casual)
                            else -> stringResource(R.string.annual)
                        },
                        color = if (type == t) GreenPrimary else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        DateField(
            label = stringResource(R.string.from_date),
            date = from,
            onPick = { from = it }
        )
        Spacer(Modifier.height(8.dp))
        DateField(
            label = stringResource(R.string.to_date),
            date = to,
            onPick = { to = it }
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = reason,
            onValueChange = { reason = it },
            label = { Text(stringResource(R.string.reason)) },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        PrimaryButton(
            text = stringResource(R.string.submit),
            enabled = !busy && reason.isNotBlank() && !to.isBefore(from),
            onClick = {
                reqVm.submitLeave(
                    profile, employee,
                    LeaveRequest(
                        type = type,
                        fromDate = from.toString(),
                        toDate = to.toString(),
                        reason = reason
                    )
                ) { onDone() }
            }
        )
    }
}

@Composable
private fun VisitForm(
    reqVm: RequestsViewModel,
    profile: UserProfile,
    employee: Employee,
    onDone: () -> Unit
) {
    var purpose by remember { mutableStateOf("") }
    var place by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var timeMinutes by remember { mutableStateOf(9 * 60) }
    val busy by reqVm.busy.collectAsState()

    SectionCard(title = stringResource(R.string.visit_request)) {
        OutlinedTextField(
            value = purpose,
            onValueChange = { purpose = it },
            label = { Text(stringResource(R.string.purpose)) },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = place,
            onValueChange = { place = it },
            label = { Text(stringResource(R.string.place)) },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        DateField(
            label = stringResource(R.string.visit_time),
            date = date,
            onPick = { date = it }
        )
        Spacer(Modifier.height(8.dp))
        TimeField(
            label = stringResource(R.string.visit_time),
            minutes = timeMinutes,
            onPick = { timeMinutes = it }
        )
        Spacer(Modifier.height(12.dp))
        PrimaryButton(
            text = stringResource(R.string.submit),
            enabled = !busy && purpose.isNotBlank() && place.isNotBlank(),
            onClick = {
                reqVm.submitVisit(
                    profile, employee,
                    VisitRequest(
                        purpose = purpose,
                        place = place,
                        date = date.toString(),
                        timeMinutes = timeMinutes
                    )
                ) { onDone() }
            }
        )
    }
}

@Composable
fun DateField(label: String, date: LocalDate, onPick: (LocalDate) -> Unit) {
    val context = LocalContext.current
    OutlinedButton(
        onClick = {
            val cal = Calendar.getInstance().apply {
                set(date.year, date.monthValue - 1, date.dayOfMonth)
            }
            DatePickerDialog(
                context,
                { _, y, m, d -> onPick(LocalDate.of(y, m + 1, d)) },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
            ).show()
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("$label: $date")
    }
}

@Composable
fun TimeField(label: String, minutes: Int, onPick: (Int) -> Unit) {
    val context = LocalContext.current
    OutlinedButton(
        onClick = {
            TimePickerDialog(
                context,
                { _, h, m -> onPick(h * 60 + m) },
                minutes / 60,
                minutes % 60,
                false
            ).show()
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("$label: ${formatMinutes(minutes)}")
    }
}
