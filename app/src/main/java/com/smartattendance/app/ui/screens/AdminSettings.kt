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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.smartattendance.app.R
import com.smartattendance.app.data.OrgSettings
import com.smartattendance.app.data.Shift
import com.smartattendance.app.data.UserProfile
import com.smartattendance.app.ui.AdminViewModel
import com.smartattendance.app.ui.components.PrimaryButton
import com.smartattendance.app.ui.components.SecondaryButton
import com.smartattendance.app.ui.components.SectionCard
import com.smartattendance.app.ui.theme.GreenPrimary
import com.smartattendance.app.util.LocationHelper
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import java.time.DayOfWeek

/** Admin settings: shifts, office location + geofence, OT rate, roster, demo data. */
@Composable
fun AdminSettingsScreen(
    adminVm: AdminViewModel,
    profile: UserProfile,
    settings: OrgSettings,
    shifts: List<Shift>,
    onSettingsChanged: (OrgSettings) -> Unit
) {
    val context = LocalContext.current
    val message by adminVm.message.collectAsState()

    var otRate by remember(settings.otRatePerHour) { mutableStateOf("${settings.otRatePerHour}") }
    var radius by remember(settings.geofenceRadiusM) { mutableStateOf("${settings.geofenceRadiusM}") }
    var grace by remember(settings.lateGraceMinutes) { mutableStateOf("${settings.lateGraceMinutes}") }
    var weeklyOff by remember(settings.weeklyOffDay) { mutableStateOf(settings.weeklyOffDay) }
    var shiftName by remember { mutableStateOf("") }
    var shiftStart by remember { mutableStateOf("08:00") }
    var shiftEnd by remember { mutableStateOf("14:00") }
    var locationMsg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            stringResource(R.string.settings),
            style = MaterialTheme.typography.headlineMedium,
            color = GreenPrimary
        )

        SectionCard(title = stringResource(R.string.office_location)) {
            Text(
                if (settings.officeLat != null && settings.officeLng != null) {
                    "%.5f, %.5f".format(settings.officeLat, settings.officeLng)
                } else {
                    stringResource(R.string.set_office_location)
                },
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(8.dp))
            SecondaryButton(
                text = stringResource(R.string.set_office_location),
                onClick = {
                    busy = true
                    MainScope().launch {
                        val loc = LocationHelper.currentLocation(context)
                        if (loc != null) {
                            onSettingsChanged(
                                settings.copy(officeLat = loc.lat, officeLng = loc.lng)
                            )
                            adminVm.saveSettings(
                                settings.copy(officeLat = loc.lat, officeLng = loc.lng)
                            )
                            locationMsg = "%.5f, %.5f".format(loc.lat, loc.lng)
                        } else {
                            locationMsg = context.getString(R.string.location_unavailable)
                        }
                        busy = false
                    }
                }
            )
            locationMsg?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = radius,
                onValueChange = { radius = it.filter { c -> c.isDigit() } },
                label = { Text(stringResource(R.string.geofence_radius)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
        }

        SectionCard(title = stringResource(R.string.overtime_this_month)) {
            OutlinedTextField(
                value = otRate,
                onValueChange = { otRate = it.filter { c -> c.isDigit() } },
                label = { Text(stringResource(R.string.ot_rate)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = grace,
                onValueChange = { grace = it.filter { c -> c.isDigit() } },
                label = { Text(stringResource(R.string.grace_minutes)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.weekly_off_day), style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(DayOfWeek.SUNDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY).forEach { day ->
                    SecondaryButton(
                        text = day.name.lowercase().replaceFirstChar { it.uppercase() }.take(3),
                        onClick = { weeklyOff = day },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                text = stringResource(R.string.save),
                onClick = {
                    adminVm.saveSettings(
                        settings.copy(
                            otRatePerHour = otRate.toIntOrNull() ?: settings.otRatePerHour,
                            geofenceRadiusM = radius.toIntOrNull() ?: settings.geofenceRadiusM,
                            lateGraceMinutes = grace.toIntOrNull() ?: settings.lateGraceMinutes,
                            weeklyOffDay = weeklyOff
                        )
                    )
                    onSettingsChanged(
                        settings.copy(
                            otRatePerHour = otRate.toIntOrNull() ?: settings.otRatePerHour,
                            geofenceRadiusM = radius.toIntOrNull() ?: settings.geofenceRadiusM,
                            lateGraceMinutes = grace.toIntOrNull() ?: settings.lateGraceMinutes,
                            weeklyOffDay = weeklyOff
                        )
                    )
                }
            )
        }

        SectionCard(title = stringResource(R.string.manage_shifts)) {
            shifts.forEach { shift ->
                Text(
                    "${shift.name} • ${shift.startMinutes / 60}:${"%02d".format(shift.startMinutes % 60)} – ${shift.endMinutes / 60}:${"%02d".format(shift.endMinutes % 60)}",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = shiftName,
                onValueChange = { shiftName = it },
                label = { Text(stringResource(R.string.shift_name)) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = shiftStart,
                    onValueChange = { shiftStart = it },
                    label = { Text(stringResource(R.string.start_time)) },
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = shiftEnd,
                    onValueChange = { shiftEnd = it },
                    label = { Text(stringResource(R.string.end_time)) },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            PrimaryButton(
                text = stringResource(R.string.save),
                enabled = shiftName.isNotBlank(),
                onClick = {
                    fun parse(t: String): Int? {
                        val parts = t.split(":")
                        if (parts.size != 2) return null
                        val h = parts[0].toIntOrNull() ?: return null
                        val m = parts[1].toIntOrNull() ?: return null
                        return h * 60 + m
                    }
                    val start = parse(shiftStart)
                    val end = parse(shiftEnd)
                    if (start != null && end != null && end > start) {
                        adminVm.saveShift(
                            Shift(
                                id = "shift-${System.currentTimeMillis()}",
                                orgId = profile.orgId,
                                name = shiftName,
                                startMinutes = start,
                                endMinutes = end
                            )
                        )
                        shiftName = ""
                    }
                }
            )
            Spacer(Modifier.height(12.dp))
            SecondaryButton(
                text = stringResource(R.string.publish_roster),
                onClick = {
                    val shift = shifts.firstOrNull()
                    if (shift != null) adminVm.publishRoster(profile, shift, settings, 14)
                }
            )
        }

        SectionCard(title = stringResource(R.string.seed_demo_data)) {
            PrimaryButton(
                text = stringResource(R.string.seed_demo_data),
                onClick = { adminVm.seedDemo(profile, shifts.firstOrNull()) }
            )
        }

        message?.let {
            val text = when {
                it == "settings_saved" -> stringResource(R.string.settings_saved)
                it == "demo_data_loaded" -> stringResource(R.string.demo_data_loaded)
                it.startsWith("roster_published") -> stringResource(
                    R.string.roster_published, it.substringAfter(":")
                )
                else -> it
            }
            Text(text, color = GreenPrimary)
        }
    }
}
