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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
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
import com.smartattendance.app.data.DayReport
import com.smartattendance.app.data.Employee
import com.smartattendance.app.data.OrgSettings
import com.smartattendance.app.data.Shift
import com.smartattendance.app.data.UserProfile
import com.smartattendance.app.ui.ReportViewModel
import com.smartattendance.app.ui.components.EmptyState
import com.smartattendance.app.ui.components.LabelValue
import com.smartattendance.app.ui.components.PrimaryButton
import com.smartattendance.app.ui.components.SectionCard
import com.smartattendance.app.ui.components.StatBox
import com.smartattendance.app.ui.theme.GreenPrimary
import com.smartattendance.app.ui.theme.OrangePrimary
import com.smartattendance.app.util.ExportUtils
import com.smartattendance.app.util.formatDuration
import com.smartattendance.app.util.formatMonth
import com.smartattendance.app.util.formatTime
import java.time.LocalDate

/** Monthly attendance report: calendar-style list + PDF / Excel export. */
@Composable
fun ReportScreen(
    reportVm: ReportViewModel,
    profile: UserProfile,
    employee: Employee,
    settings: OrgSettings,
    shifts: List<Shift>
) {
    val context = LocalContext.current
    val today = LocalDate.now()
    var year by remember { mutableStateOf(today.year) }
    var month by remember { mutableStateOf(today.monthValue) }
    val data by reportVm.myData.collectAsState()
    val loading by reportVm.loading.collectAsState()
    var exportMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(profile.uid, year, month) {
        reportVm.loadMine(profile, employee, settings, shifts, year, month)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            stringResource(R.string.attendance_report),
            style = MaterialTheme.typography.headlineMedium,
            color = GreenPrimary
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            PrimaryButton(
                text = "‹",
                onClick = {
                    if (month == 1) { month = 12; year-- } else month--
                },
                modifier = Modifier.weight(1f)
            )
            Text(
                formatMonth(year, month),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(3f).padding(top = 10.dp),
            )
            PrimaryButton(
                text = "›",
                onClick = {
                    if (month == 12) { month = 1; year++ } else month++
                },
                modifier = Modifier.weight(1f)
            )
        }

        val summary = data?.summary
        if (summary != null) {
            SectionCard(title = formatMonth(year, month)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatBox(stringResource(R.string.present), "${summary.present}", GreenPrimary, Modifier.weight(1f))
                    StatBox(stringResource(R.string.absent), "${summary.absent}", MaterialTheme.colorScheme.error, Modifier.weight(1f))
                    StatBox(stringResource(R.string.leaves), "${summary.leaves}", OrangePrimary, Modifier.weight(1f))
                    StatBox(stringResource(R.string.on_duty), "${summary.onDuty}", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                LabelValue(stringResource(R.string.overtime_this_month), formatDuration(summary.otMinutes))
                LabelValue(stringResource(R.string.ot_pay, ""), "${summary.otPayRs}")
                LabelValue(stringResource(R.string.total_hours), formatDuration(summary.workedMinutes))
            }
        }

        val days = data?.days.orEmpty()
        if (days.isEmpty() && !loading) {
            EmptyState(stringResource(R.string.no_data_month))
        } else {
            days.forEach { day -> DayRow(day) }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PrimaryButton(
                text = stringResource(R.string.export_pdf),
                modifier = Modifier.weight(1f),
                onClick = {
                    val rows = ExportUtils.rowsFromDays(employee.name, days)
                    val name = "attendance_${employee.employeeId}_${year}_${"%02d".format(month)}.pdf"
                    val saved = ExportUtils.savePdf(
                        context, name,
                        "${employee.name} — ${formatMonth(year, month)}", rows
                    )
                    exportMsg = if (saved != null) context.getString(R.string.export_done)
                    else context.getString(R.string.export_failed)
                }
            )
            PrimaryButton(
                text = stringResource(R.string.export_excel),
                modifier = Modifier.weight(1f),
                onClick = {
                    val rows = ExportUtils.rowsFromDays(employee.name, days)
                    val name = "attendance_${employee.employeeId}_${year}_${"%02d".format(month)}.csv"
                    val saved = ExportUtils.saveCsv(context, name, ExportUtils.toCsv(rows))
                    exportMsg = if (saved != null) context.getString(R.string.export_done)
                    else context.getString(R.string.export_failed)
                }
            )
        }
        exportMsg?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = GreenPrimary)
        }
    }
}

@Composable
private fun DayRow(day: DayReport) {
    val status = when {
        day.isOff -> stringResource(R.string.weekly_off)
        day.leaveType != null -> "${stringResource(R.string.leaves)} (${day.leaveType})"
        day.onDuty -> stringResource(R.string.on_duty)
        day.checkInMs != null -> if (day.isLate) "${stringResource(R.string.present)} • ${stringResource(R.string.late)}"
        else stringResource(R.string.present)
        else -> stringResource(R.string.absent)
    }
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(day.date, style = MaterialTheme.typography.titleMedium)
                Text(
                    "${day.checkInMs?.let { formatTime(it) } ?: "-"} – ${day.checkOutMs?.let { formatTime(it) } ?: "-"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                Text(status, style = MaterialTheme.typography.bodyMedium)
                if (day.otMinutes > 0) {
                    Text(
                        "OT ${formatDuration(day.otMinutes)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = OrangePrimary
                    )
                }
            }
        }
    }
}
