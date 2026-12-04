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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.smartattendance.app.R
import com.smartattendance.app.data.RosterDay
import com.smartattendance.app.ui.HomeViewModel
import com.smartattendance.app.ui.components.EmptyState
import com.smartattendance.app.ui.components.SectionCard
import com.smartattendance.app.ui.theme.GreenPrimary
import com.smartattendance.app.ui.theme.OrangePrimary
import com.smartattendance.app.util.formatShortDate
import java.time.LocalDate

/** Upcoming Shift Details — dated roster list with the weekly off day shown. */
@Composable
fun ShiftsScreen(homeVm: HomeViewModel) {
    val data by homeVm.data.collectAsState()
    val roster = data.upcomingRoster

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            stringResource(R.string.upcoming_shift_details),
            style = MaterialTheme.typography.headlineMedium,
            color = GreenPrimary
        )
        if (roster.isEmpty()) {
            SectionCard(title = stringResource(R.string.upcoming_shift_details)) {
                EmptyState(stringResource(R.string.no_roster))
            }
        } else {
            roster.forEach { day ->
                RosterRow(day)
            }
        }
    }
}

@Composable
private fun RosterRow(day: RosterDay) {
    val date = runCatching { LocalDate.parse(day.date) }.getOrNull()
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (day.isOff) OrangePrimary.copy(alpha = 0.12f)
            else MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    date?.dayOfWeek?.name?.lowercase()
                        ?.replaceFirstChar { it.uppercase() } ?: day.date,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    date?.let { formatShortDate(it) } ?: day.date,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                if (day.isOff) stringResource(R.string.weekly_off) else day.shiftName,
                style = MaterialTheme.typography.titleMedium,
                color = if (day.isOff) OrangePrimary else GreenPrimary
            )
        }
    }
}
