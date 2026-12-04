package com.smartattendance.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.smartattendance.app.data.OrgSettings
import com.smartattendance.app.data.Shift
import com.smartattendance.app.data.UserProfile
import com.smartattendance.app.ui.ReportViewModel
import com.smartattendance.app.ui.components.EmptyState
import com.smartattendance.app.ui.components.LabelValue
import com.smartattendance.app.ui.components.PrimaryButton
import com.smartattendance.app.ui.components.SectionCard
import com.smartattendance.app.ui.theme.GreenPrimary
import com.smartattendance.app.ui.theme.OrangePrimary
import com.smartattendance.app.util.ExportUtils
import com.smartattendance.app.util.formatDuration
import com.smartattendance.app.util.formatMonth
import com.smartattendance.app.util.formatTime
import java.time.LocalDate

/** Admin reports: team daily report + per-employee monthly report + export. */
@Composable
fun AdminReportsScreen(
    reportVm: ReportViewModel,
    profile: UserProfile,
    settings: OrgSettings,
    shifts: List<Shift>
) {
    val context = LocalContext.current
    val today = LocalDate.now()
    var year by remember { mutableStateOf(today.year) }
    var month by remember { mutableStateOf(today.monthValue) }
    val team by reportVm.teamData.collectAsState()
    val loading by reportVm.loading.collectAsState()
    var exportMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(profile.uid, year, month) {
        reportVm.loadTeam(profile, settings, shifts, year, month)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            stringResource(R.string.reports),
            style = MaterialTheme.typography.headlineMedium,
            color = GreenPrimary
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            PrimaryButton(
                text = "‹",
                onClick = { if (month == 1) { month = 12; year-- } else month-- },
                modifier = Modifier.weight(1f)
            )
            Text(
                formatMonth(year, month),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(3f).padding(top = 10.dp)
            )
            PrimaryButton(
                text = "›",
                onClick = { if (month == 12) { month = 1; year++ } else month++ },
                modifier = Modifier.weight(1f)
            )
        }

        SectionCard(title = stringResource(R.string.monthly_report)) {
            val totalPresent = team.sumOf { it.summary.present }
            val totalAbsent = team.sumOf { it.summary.absent }
            val totalLeaves = team.sumOf { it.summary.leaves }
            val totalOnDuty = team.sumOf { it.summary.onDuty }
            val max = maxOf(totalPresent, totalAbsent, totalLeaves, totalOnDuty, 1)
            MonthBar(stringResource(R.string.present), totalPresent, max, GreenPrimary)
            MonthBar(stringResource(R.string.absent), totalAbsent, max, MaterialTheme.colorScheme.error)
            MonthBar(stringResource(R.string.leaves), totalLeaves, max, OrangePrimary)
            MonthBar(stringResource(R.string.on_duty), totalOnDuty, max, MaterialTheme.colorScheme.primary)
        }

        SectionCard(title = stringResource(R.string.team_daily_report)) {
            if (team.isEmpty() && !loading) {
                EmptyState(stringResource(R.string.no_data_month))
            }
            team.forEach { data ->
                val todayDay = data.days.firstOrNull { it.date == today.toString() }
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(data.employee.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (data.employee.isDemo) stringResource(R.string.demo) else "",
                                color = OrangePrimary
                            )
                        }
                        LabelValue(
                            stringResource(R.string.present),
                            "${data.summary.present} • ${stringResource(R.string.absent)} ${data.summary.absent} • ${stringResource(R.string.leaves)} ${data.summary.leaves} • ${stringResource(R.string.on_duty)} ${data.summary.onDuty}"
                        )
                        LabelValue(
                            stringResource(R.string.overtime_this_month),
                            "${formatDuration(data.summary.otMinutes)} • Rs. ${data.summary.otPayRs}"
                        )
                        todayDay?.let { d ->
                            LabelValue(
                                stringResource(R.string.todays_activities),
                                "${d.checkInMs?.let { formatTime(it) } ?: "-"} – ${d.checkOutMs?.let { formatTime(it) } ?: "-"}"
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryButton(
                                text = stringResource(R.string.export_pdf),
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    val rows = ExportUtils.rowsFromDays(data.employee.name, data.days)
                                    val name = "attendance_${data.employee.employeeId}_${year}_${"%02d".format(month)}.pdf"
                                    val saved = ExportUtils.savePdf(
                                        context, name,
                                        "${data.employee.name} — ${formatMonth(year, month)}", rows
                                    )
                                    exportMsg = if (saved != null) context.getString(R.string.export_done)
                                    else context.getString(R.string.export_failed)
                                }
                            )
                            PrimaryButton(
                                text = stringResource(R.string.export_excel),
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    val rows = ExportUtils.rowsFromDays(data.employee.name, data.days)
                                    val name = "attendance_${data.employee.employeeId}_${year}_${"%02d".format(month)}.csv"
                                    val saved = ExportUtils.saveCsv(context, name, ExportUtils.toCsv(rows))
                                    exportMsg = if (saved != null) context.getString(R.string.export_done)
                                    else context.getString(R.string.export_failed)
                                }
                            )
                        }
                    }
                }
            }
        }
        exportMsg?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = GreenPrimary)
        }
    }
}

/** One horizontal bar of the monthly team chart. */
@Composable
private fun MonthBar(label: String, value: Int, max: Int, color: androidx.compose.ui.graphics.Color) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text("$value", style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .background(
                    MaterialTheme.colorScheme.surfaceVariant,
                    RoundedCornerShape(6.dp)
                )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction = (value.toFloat() / max).coerceIn(0.05f, 1f))
                    .height(12.dp)
                    .background(color, RoundedCornerShape(6.dp))
            )
        }
    }
}
