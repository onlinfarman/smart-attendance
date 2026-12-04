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
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.smartattendance.app.R
import com.smartattendance.app.data.Employee
import com.smartattendance.app.data.OrgSettings
import com.smartattendance.app.data.Punch
import com.smartattendance.app.data.PunchType
import com.smartattendance.app.data.Shift
import com.smartattendance.app.data.UserProfile
import com.smartattendance.app.domain.formatDistance
import com.smartattendance.app.domain.minutesOfDay
import com.smartattendance.app.ui.HomeViewModel
import com.smartattendance.app.ui.components.EmptyState
import com.smartattendance.app.ui.components.LabelValue
import com.smartattendance.app.ui.components.PunchButton
import com.smartattendance.app.ui.components.SecondaryButton
import com.smartattendance.app.ui.components.SectionCard
import com.smartattendance.app.ui.components.StatBox
import com.smartattendance.app.ui.theme.GreenPrimary
import com.smartattendance.app.ui.theme.OrangePrimary
import com.smartattendance.app.util.formatDate
import com.smartattendance.app.util.formatDuration
import com.smartattendance.app.util.formatHours
import com.smartattendance.app.util.formatMinutes
import com.smartattendance.app.util.formatTime
import java.time.LocalTime

@Composable
fun HomeScreen(
    homeVm: HomeViewModel,
    profile: UserProfile,
    employee: Employee,
    settings: OrgSettings,
    shifts: List<Shift>,
    onPunch: (PunchType) -> Unit,
    onAutoScan: () -> Unit,
    onNotifications: () -> Unit
) {
    val data by homeVm.data.collectAsState()
    val loading by homeVm.loading.collectAsState()

    LaunchedEffect(profile.uid) {
        homeVm.load(profile, employee, settings, shifts)
    }

    val hour = LocalTime.now().hour
    val greeting = when {
        hour < 12 -> stringResource(R.string.good_morning)
        hour < 17 -> stringResource(R.string.good_afternoon)
        else -> stringResource(R.string.good_evening)
    }
    val shift = data.currentShift
    val nowMinutes = minutesOfDay(LocalTime.now())
    val endsIn = shift?.let { it.endMinutes - nowMinutes }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header: photo, greeting, sync state, notifications.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (employee.photoUrl.isNotBlank()) {
                AsyncImage(
                    model = employee.photoUrl,
                    contentDescription = null,
                    modifier = Modifier.size(52.dp).clip(CircleShape)
                )
            } else {
                Icon(
                    Icons.Filled.Person,
                    contentDescription = null,
                    tint = GreenPrimary,
                    modifier = Modifier.size(52.dp)
                )
            }
            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    "$greeting, ${employee.name}!",
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    formatDate(System.currentTimeMillis()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (data.pendingSync > 0) {
                Icon(
                    Icons.Filled.CloudOff,
                    contentDescription = stringResource(R.string.pending_sync),
                    tint = OrangePrimary
                )
            }
            IconButton(onClick = onNotifications) {
                Icon(Icons.Filled.Notifications, contentDescription = stringResource(R.string.notifications))
            }
        }

        // Check In / Check Out (KPITB-style big buttons).
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PunchButton(
                label = stringResource(R.string.check_in),
                timeText = data.todayIn?.let { formatTime(it.timestampMs) }
                    ?: stringResource(R.string.not_checked_in),
                color = GreenPrimary,
                enabled = data.todayIn == null,
                onClick = { onPunch(PunchType.IN) },
                modifier = Modifier.weight(1f)
            )
            PunchButton(
                label = stringResource(R.string.check_out),
                timeText = data.todayOut?.let { formatTime(it.timestampMs) }
                    ?: stringResource(R.string.not_checked_out),
                color = OrangePrimary,
                enabled = data.todayIn != null && data.todayOut == null,
                onClick = { onPunch(PunchType.OUT) },
                modifier = Modifier.weight(1f)
            )
        }

        // Auto face-scan kiosk: walk up to the camera, attendance is marked.
        SecondaryButton(
            text = stringResource(R.string.auto_scan),
            onClick = onAutoScan
        )

        // Shift Information.
        if (shift != null) {
            SectionCard(title = stringResource(R.string.shift_information)) {
                LabelValue(shift.name, "${formatMinutes(shift.startMinutes)} - ${formatMinutes(shift.endMinutes)}")
                if (endsIn != null && endsIn > 0) {
                    LabelValue(
                        "",
                        stringResource(
                            R.string.ends_in, endsIn / 60, endsIn % 60
                        )
                    )
                } else if (endsIn != null) {
                    LabelValue("", stringResource(R.string.shift_ended))
                }
            }
        }

        // Attendance Summary of current month.
        SectionCard(title = stringResource(R.string.attendance_summary)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatBox(stringResource(R.string.present), "${data.summary.present}", GreenPrimary, Modifier.weight(1f))
                StatBox(stringResource(R.string.absent), "${data.summary.absent}", MaterialTheme.colorScheme.error, Modifier.weight(1f))
                StatBox(stringResource(R.string.leaves), "${data.summary.leaves}", OrangePrimary, Modifier.weight(1f))
                StatBox(stringResource(R.string.on_duty), "${data.summary.onDuty}", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatBox(stringResource(R.string.late), "${data.summary.late}", OrangePrimary, Modifier.weight(1f))
                StatBox(
                    stringResource(R.string.total_hours),
                    formatDuration(data.summary.workedMinutes),
                    MaterialTheme.colorScheme.onSurface,
                    Modifier.weight(1f)
                )
            }
        }

        // Overtime — first-class card.
        SectionCard(title = stringResource(R.string.overtime_this_month)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.ot_hours, formatHours(data.summary.otMinutes)),
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = OrangePrimary
                )
                Text(
                    stringResource(R.string.ot_pay, "${data.summary.otPayRs}"),
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }

        // Today's Activities.
        SectionCard(title = stringResource(R.string.todays_activities)) {
            if (data.todayActivities.isEmpty()) {
                EmptyState(stringResource(R.string.not_checked_in))
            } else {
                data.todayActivities.forEach { punch ->
                    ActivityRow(punch)
                }
            }
            if (data.pendingSync > 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.pending_sync),
                    style = MaterialTheme.typography.bodyMedium,
                    color = OrangePrimary
                )
            }
        }

        if (loading) {
            Text(
                stringResource(R.string.loading),
                modifier = Modifier.align(Alignment.CenterHorizontally),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ActivityRow(punch: Punch) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                if (punch.type == PunchType.IN) stringResource(R.string.check_in)
                else stringResource(R.string.check_out),
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                "${formatTime(punch.timestampMs)} • ${stringResource(R.string.gps_verified)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (punch.distanceFromOfficeM > 0) {
                Text(
                    formatDistance(punch.distanceFromOfficeM),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Text(
            if (punch.synced) stringResource(R.string.synced)
            else stringResource(R.string.pending_sync),
            style = MaterialTheme.typography.bodyMedium,
            color = if (punch.synced) GreenPrimary else OrangePrimary
        )
    }
}
