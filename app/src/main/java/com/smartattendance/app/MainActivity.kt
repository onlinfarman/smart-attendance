package com.smartattendance.app

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import com.google.firebase.FirebaseApp
import com.smartattendance.app.data.Employee
import com.smartattendance.app.data.FirebaseRepo
import com.smartattendance.app.data.Prefs
import com.smartattendance.app.data.PunchType
import com.smartattendance.app.data.Role
import com.smartattendance.app.data.SyncManager
import com.smartattendance.app.data.local.AppDatabase
import com.smartattendance.app.ui.AdminViewModel
import com.smartattendance.app.ui.AutoScanViewModel
import com.smartattendance.app.ui.HomeViewModel
import com.smartattendance.app.ui.PunchViewModel
import com.smartattendance.app.ui.ReportViewModel
import com.smartattendance.app.ui.RequestsViewModel
import com.smartattendance.app.ui.SessionState
import com.smartattendance.app.ui.SessionViewModel
import com.smartattendance.app.ui.ViewModelFactory
import com.smartattendance.app.ui.screens.AdminApprovalsScreen
import com.smartattendance.app.ui.screens.AdminDashboardScreen
import com.smartattendance.app.ui.screens.AdminReportsScreen
import com.smartattendance.app.ui.screens.AdminSettingsScreen
import com.smartattendance.app.ui.screens.AdminStaffScreen
import com.smartattendance.app.ui.screens.AutoScanScreen
import com.smartattendance.app.ui.screens.EmployeeForm
import com.smartattendance.app.ui.screens.HomeScreen
import com.smartattendance.app.ui.screens.LoginScreen
import com.smartattendance.app.ui.screens.NotificationsScreen
import com.smartattendance.app.ui.screens.OrgSetupScreen
import com.smartattendance.app.ui.screens.RegisterScreen
import com.smartattendance.app.ui.screens.ProfileScreen
import com.smartattendance.app.ui.screens.PunchScreen
import com.smartattendance.app.ui.screens.ReportScreen
import com.smartattendance.app.ui.screens.RequestsScreen
import com.smartattendance.app.ui.screens.ShiftsScreen
import com.smartattendance.app.ui.theme.GreenPrimary
import com.smartattendance.app.ui.theme.SmartAttendanceTheme
import java.util.Locale

class MainActivity : ComponentActivity() {

    private lateinit var repo: FirebaseRepo
    private lateinit var sync: SyncManager
    private lateinit var prefs: Prefs
    private lateinit var factory: ViewModelFactory

    /** Apply the saved language (English/Urdu) to the base context. */
    override fun attachBaseContext(newBase: Context) {
        val lang = Prefs(newBase).language
        val locale = Locale(lang)
        Locale.setDefault(locale)
        val config = Configuration(newBase.resources.configuration)
        config.setLocale(locale)
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        // Without google-services.json Firebase is not initialised and
        // FirebaseRepo would crash on launch — show a setup screen instead.
        if (FirebaseApp.getApps(this).isEmpty()) {
            setContent {
                SmartAttendanceTheme { SetupNeededScreen() }
            }
            return
        }
        repo = FirebaseRepo(this)
        val db = Room.databaseBuilder(this, AppDatabase::class.java, "smart-attendance.db")
            .fallbackToDestructiveMigration()
            .build()
        sync = SyncManager(db, repo)
        factory = ViewModelFactory(repo, sync, prefs, db)

        setContent {
            SmartAttendanceTheme {
                val sessionVm: SessionViewModel = activityViewModel { factory.session() }
                val homeVm: HomeViewModel = activityViewModel { factory.home() }
                val punchVm: PunchViewModel = activityViewModel { factory.punch() }
                val autoScanVm: AutoScanViewModel = activityViewModel { factory.autoScan() }
                val reqVm: RequestsViewModel = activityViewModel { factory.requests() }
                val reportVm: ReportViewModel = activityViewModel { factory.report() }
                val adminVm: AdminViewModel = activityViewModel { factory.admin() }

                // Recreate the activity when the user switches language.
                sessionVm.onLanguageChanged = { recreate() }

                val state by sessionVm.state.collectAsState()
                val navController = rememberNavController()

                when (val s = state) {
                    is SessionState.Loading -> {
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = androidx.compose.ui.Alignment.Center
                        ) {
                            androidx.compose.material3.CircularProgressIndicator()
                        }
                    }
                    is SessionState.SignedOut -> {
                        NavHost(navController, startDestination = "login") {
                            composable("login") {
                                LoginScreen(
                                    session = sessionVm,
                                    onSignedIn = { sessionVm.refresh() },
                                    onRegister = { navController.navigate("register") }
                                )
                            }
                            composable("register") {
                                RegisterScreen(
                                    session = sessionVm,
                                    onDone = { sessionVm.refresh() },
                                    onBackToLogin = { navController.popBackStack() }
                                )
                            }
                        }
                    }
                    is SessionState.NeedsOrg -> {
                        NavHost(navController, startDestination = "org_setup") {
                            composable("org_setup") {
                                OrgSetupScreen(sessionVm) { sessionVm.refresh() }
                            }
                        }
                    }
                    is SessionState.Ready -> {
                        val isAdmin = s.profile.role == Role.ADMIN
                        val start = if (isAdmin) "admin_dashboard" else "employee_home"
                        var editingEmployee by remember { mutableStateOf<Employee?>(null) }
                        // Settings edits made in AdminSettings are held here so the
                        // session state (and Home) sees the new values immediately.
                        var liveSettings by remember(s.settings) { mutableStateOf(s.settings) }

                        Scaffold(
                            bottomBar = {
                                AppBottomBar(navController, isAdmin)
                            }
                        ) { padding ->
                            NavHost(
                                navController = navController,
                                startDestination = start,
                                modifier = Modifier.padding(padding)
                            ) {
                                composable("employee_home") {
                                    HomeScreen(
                                        homeVm = homeVm,
                                        profile = s.profile,
                                        employee = s.employee,
                                        settings = liveSettings,
                                        shifts = s.shifts,
                                        onPunch = { type ->
                                            navController.navigate("punch/${type.name}")
                                        },
                                        onAutoScan = { navController.navigate("auto_scan") },
                                        onNotifications = { navController.navigate("notifications") }
                                    )
                                }
                                composable("punch/{type}") { backStack ->
                                    val type = PunchType.valueOf(
                                        backStack.arguments?.getString("type") ?: "IN"
                                    )
                                    PunchScreen(
                                        punchVm = punchVm,
                                        profile = s.profile,
                                        employee = s.employee,
                                        settings = liveSettings,
                                        shift = s.shifts.firstOrNull { it.id == s.employee.shiftId }
                                            ?: s.shifts.firstOrNull(),
                                        type = type,
                                        onDone = {
                                            homeVm.load(s.profile, s.employee, liveSettings, s.shifts)
                                            navController.popBackStack()
                                        },
                                        onCancel = { navController.popBackStack() }
                                    )
                                }
                                composable("auto_scan") {
                                    AutoScanScreen(
                                        autoScanVm = autoScanVm,
                                        profile = s.profile,
                                        settings = liveSettings,
                                        shifts = s.shifts,
                                        onDone = { navController.popBackStack() }
                                    )
                                }
                                composable("shifts") { ShiftsScreen(homeVm) }
                                composable("requests") {
                                    RequestsScreen(reqVm, s.profile, s.employee)
                                }
                                composable("report") {
                                    ReportScreen(reportVm, s.profile, s.employee, liveSettings, s.shifts)
                                }
                                composable("profile") {
                                    ProfileScreen(sessionVm, repo, s.profile, s.employee) {
                                        // Session state flips to SignedOut; the
                                        // login NavHost takes over automatically.
                                        sessionVm.refresh()
                                    }
                                }
                                composable("notifications") {
                                    NotificationsScreen(repo, s.profile)
                                }
                                composable("admin_dashboard") {
                                    AdminDashboardScreen(
                                        adminVm = adminVm,
                                        profile = s.profile,
                                        settings = liveSettings,
                                        shifts = s.shifts,
                                        onStaff = { navController.navigate("admin_staff") },
                                        onApprovals = { navController.navigate("admin_approvals") },
                                        onAutoScan = { navController.navigate("auto_scan") }
                                    )
                                }
                                composable("admin_staff") {
                                    AdminStaffScreen(
                                        adminVm = adminVm,
                                        profile = s.profile,
                                        shifts = s.shifts,
                                        onEdit = { emp ->
                                            editingEmployee = emp
                                            navController.navigate("admin_staff_edit")
                                        }
                                    )
                                }
                                composable("admin_staff_edit") {
                                    editingEmployee?.let { emp ->
                                        EmployeeForm(
                                            adminVm = adminVm,
                                            profile = s.profile,
                                            shifts = s.shifts,
                                            employee = emp,
                                            onDone = { navController.popBackStack() }
                                        )
                                    }
                                }
                                composable("admin_approvals") {
                                    AdminApprovalsScreen(adminVm, s.profile)
                                }
                                composable("admin_reports") {
                                    AdminReportsScreen(reportVm, s.profile, liveSettings, s.shifts)
                                }
                                composable("admin_settings") {
                                    AdminSettingsScreen(
                                        adminVm = adminVm,
                                        profile = s.profile,
                                        settings = liveSettings,
                                        shifts = s.shifts,
                                        onSettingsChanged = { liveSettings = it }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** Activity-scoped ViewModel creation from the plain factory. */
    private inline fun <reified T : ViewModel> activityViewModel(
        noinline create: () -> T
    ): T {
        val f = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <V : ViewModel> create(modelClass: Class<V>): V = create() as V
        }
        return ViewModelProvider(this, f)[T::class.java]
    }
}

private data class BottomItem(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector
)

/** Shown instead of crashing when Firebase is not configured yet. */
@Composable
private fun SetupNeededScreen() {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
    ) {
        Image(
            painter = painterResource(R.drawable.app_logo),
            contentDescription = null,
            modifier = Modifier.size(112.dp).clip(RoundedCornerShape(28.dp))
        )
        Spacer(Modifier.height(24.dp))
        Text(
            stringResource(R.string.setup_needed_title),
            style = MaterialTheme.typography.headlineSmall,
            color = GreenPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.setup_needed_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun AppBottomBar(navController: NavHostController, isAdmin: Boolean) {
    val items = if (isAdmin) {
        listOf(
            BottomItem("admin_dashboard", R.string.dashboard, Icons.Filled.Dashboard),
            BottomItem("admin_staff", R.string.staff, Icons.Filled.Group),
            BottomItem("admin_approvals", R.string.approvals, Icons.Filled.Mail),
            BottomItem("admin_reports", R.string.reports, Icons.Filled.Report),
            BottomItem("admin_settings", R.string.settings, Icons.Filled.Settings)
        )
    } else {
        listOf(
            BottomItem("employee_home", R.string.home, Icons.Filled.Home),
            BottomItem("shifts", R.string.shifts, Icons.Filled.CalendarMonth),
            BottomItem("requests", R.string.requests, Icons.Filled.Mail),
            BottomItem("report", R.string.reports, Icons.Filled.Report),
            BottomItem("profile", R.string.profile, Icons.Filled.Person)
        )
    }
    val backStack by navController.currentBackStackEntryAsState()
    val current = backStack?.destination?.route
    // No bottom bar on the punch screen (full-screen camera) or the
    // auto-scan kiosk (full-screen camera).
    if (current?.startsWith("punch/") == true || current == "auto_scan") return
    NavigationBar {
        items.forEach { item ->
            NavigationBarItem(
                selected = current == item.route,
                onClick = {
                    navController.navigate(item.route) {
                        popUpTo(navController.graph.startDestinationId) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                icon = { Icon(item.icon, contentDescription = null) },
                label = { Text(stringResource(item.labelRes)) }
            )
        }
    }
}
