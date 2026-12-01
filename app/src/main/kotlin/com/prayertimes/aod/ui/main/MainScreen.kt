package com.prayertimes.aod.ui.main

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.prayertimes.aod.aod.AodActivity
import com.prayertimes.aod.data.AsrJuristicMethod
import com.prayertimes.aod.data.CalculationMethod
import com.prayertimes.aod.data.DisplayPowerMode
import com.prayertimes.aod.data.LocationMode
import com.prayertimes.aod.data.OfflineCities
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val TimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())

private enum class AppTab(val label: String) {
    HOME("Home"),
    PRAYERS("Prayers"),
    POWER("Power")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    viewModel: MainScreenViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var selectedTab by remember { mutableIntStateOf(0) }

    // Refresh permissions whenever user returns from Android Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        viewModel.setAodEnabled(true)
    }

    val coarseLocationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.detectCoarseLocation()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Prayer AOD", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (state.settings.aodEnabled) "Service Active" else "Service Paused",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (state.settings.aodEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                },
                actions = {
                    OutlinedButton(
                        onClick = {
                            context.startActivity(Intent(context, AodActivity::class.java))
                        },
                        modifier = Modifier.padding(end = 12.dp)
                    ) {
                        Text("Preview AOD")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                AppTab.entries.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = { Text(tab.label.take(1), fontWeight = FontWeight.Bold) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        when (AppTab.entries[selectedTab]) {
            AppTab.HOME -> HomeTab(
                modifier = Modifier.padding(innerPadding),
                state = state,
                onToggleAod = { enable ->
                    performHapticPulse(context, strong = enable)
                    if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        viewModel.setAodEnabled(enable)
                    }
                },
                onOpenAppNotifications = { openAppNotificationSettings(context) },
                onOpenFullScreenIntentSettings = { openFullScreenIntentSettings(context) },
                onOpenOverlaySettings = { openOverlaySettings(context) },
                onOpenNotificationAccess = { openNotificationListenerSettings(context) },
                onOpenBatterySettings = { openBatteryOptimizationSettings(context) }
            )

            AppTab.PRAYERS -> PrayersTab(
                modifier = Modifier.padding(innerPadding),
                state = state,
                onSetLocationMode = { mode ->
                    viewModel.setLocationMode(mode)
                    if (mode == LocationMode.AUTO_COARSE) {
                        if (ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            ) == PackageManager.PERMISSION_GRANTED
                        ) {
                            viewModel.detectCoarseLocation()
                        } else {
                            coarseLocationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                        }
                    }
                },
                onDetectLocation = {
                    if (ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        ) == PackageManager.PERMISSION_GRANTED
                    ) {
                        viewModel.detectCoarseLocation()
                    } else {
                        coarseLocationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    }
                },
                onSelectCity = viewModel::selectManualCity,
                onSelectMethod = viewModel::setCalculationMethod,
                onSelectAsr = viewModel::setAsrMethod
            )

            AppTab.POWER -> PowerTab(
                modifier = Modifier.padding(innerPadding),
                state = state,
                onSelectPowerMode = viewModel::setDisplayPowerMode,
                onToggleAutoBrightness = viewModel::setAutoBrightnessEnabled,
                onBrightnessChange = viewModel::setBrightness,
                onToggleNotifications = viewModel::setShowNotificationIcons,
                onTogglePocketMode = viewModel::setPocketModeEnabled,
                onToggleSchedule = viewModel::setScheduleEnabled,
                onPickStart = {
                    showTimePicker(context, state.settings.scheduleStartMinutes) { mins ->
                        viewModel.setScheduleStart(mins)
                    }
                },
                onPickEnd = {
                    showTimePicker(context, state.settings.scheduleEndMinutes) { mins ->
                        viewModel.setScheduleEnd(mins)
                    }
                },
                onOpenServiceNotificationSettings = { openServiceNotificationChannelSettings(context) }
            )
        }
    }
}

@Composable
private fun HomeTab(
    modifier: Modifier,
    state: MainUiState,
    onToggleAod: (Boolean) -> Unit,
    onOpenAppNotifications: () -> Unit,
    onOpenFullScreenIntentSettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onOpenBatterySettings: () -> Unit
) {
    val currentPrayer = state.prayerTimes.currentPrayer(LocalTime.now())
    val context = LocalContext.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Spacer(Modifier.height(4.dp)) }

        item {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "BUILD 2.4",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = "System-Bound Listener + Heartbeat",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                    )
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                ),
                shape = RoundedCornerShape(20.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Always-On Display",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Show iOS-style clock & prayers on screen off",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(
                        checked = state.settings.aodEnabled,
                        onCheckedChange = onToggleAod
                    )
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Today · ${state.settings.cityName}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        state.prayerTimes.asList().forEach { (name, time) ->
                            val isCurrent = name == currentPrayer
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                color = if (isCurrent) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                },
                                border = if (isCurrent) {
                                    BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                                } else null
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = name.shortName,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
                                    )
                                    Text(
                                        text = time.format(TimeFormatter),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Permissions & Setup",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    PermissionRow(
                        title = "App Notifications",
                        subtitle = "Must be ON for AOD trigger (mute only 'Prayer AOD Service' channel if desired)",
                        granted = state.permissions.notificationsEnabled,
                        actionLabel = "Enable",
                        onClick = onOpenAppNotifications
                    )
                    HorizontalDivider()
                    PermissionRow(
                        title = "Full-Screen Intent (Lock Screen)",
                        subtitle = "Required on Android 14+ to wake AOD when screen turns off",
                        granted = state.permissions.fullScreenIntentGranted,
                        actionLabel = "Allow",
                        onClick = onOpenFullScreenIntentSettings
                    )
                    HorizontalDivider()
                    PermissionRow(
                        title = "Display over other apps",
                        subtitle = "Fallback overlay permission for background launch",
                        granted = state.permissions.overlayGranted,
                        actionLabel = "Grant",
                        onClick = onOpenOverlaySettings
                    )
                    HorizontalDivider()
                    PermissionRow(
                        title = "Notification Access",
                        subtitle = "Optional — shows app icons on AOD",
                        granted = state.permissions.notificationAccessGranted,
                        actionLabel = "Enable",
                        onClick = onOpenNotificationAccess
                    )
                    HorizontalDivider()
                    PermissionRow(
                        title = "Unrestricted Battery",
                        subtitle = "Recommended so OS doesn't stop AOD service",
                        granted = state.permissions.batteryUnrestricted,
                        actionLabel = "Allow",
                        onClick = onOpenBatterySettings
                    )
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Service Diagnostics (Last 10 Events)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Keepalive Service: ${if (state.isServiceRunning) "Running" else "Stopped"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.isServiceRunning) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                        fontWeight = FontWeight.Medium
                    )
                    HorizontalDivider()
                    val recentLines = state.eventLog.takeLast(10)
                    if (recentLines.isEmpty()) {
                        Text(
                            text = "No events recorded yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        recentLines.forEach { line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val text = state.eventLog.joinToString("\n").ifBlank { "No events recorded." }
                                val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                                cm?.setPrimaryClip(android.content.ClipData.newPlainText("Prayer AOD Log", text))
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Copy Log")
                        }
                        OutlinedButton(
                            onClick = {
                                val text = state.eventLog.joinToString("\n").ifBlank { "No events recorded." }
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Prayer AOD Diagnostics (BUILD 2.0)")
                                    putExtra(Intent.EXTRA_TEXT, text)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Share Event Log"))
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Share Log")
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    actionLabel: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (granted) {
            Text(
                text = "Granted",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        } else {
            TextButton(onClick = onClick) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun PrayersTab(
    modifier: Modifier,
    state: MainUiState,
    onSetLocationMode: (LocationMode) -> Unit,
    onDetectLocation: () -> Unit,
    onSelectCity: (com.prayertimes.aod.data.CityPreset) -> Unit,
    onSelectMethod: (CalculationMethod) -> Unit,
    onSelectAsr: (AsrJuristicMethod) -> Unit
) {
    var cityMenuExpanded by remember { mutableStateOf(false) }
    var methodMenuExpanded by remember { mutableStateOf(false) }
    var asrMenuExpanded by remember { mutableStateOf(false) }
    val currentPrayer = state.prayerTimes.currentPrayer(LocalTime.now())
    val context = LocalContext.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Spacer(Modifier.height(4.dp)) }

        item {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "BUILD 2.4",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = "System-Bound Listener + Heartbeat",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                    )
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Location (Offline Calculation)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = state.settings.locationMode == LocationMode.AUTO_COARSE,
                            onClick = { onSetLocationMode(LocationMode.AUTO_COARSE) },
                            label = { Text("Auto (Coarse)") }
                        )
                        FilterChip(
                            selected = state.settings.locationMode == LocationMode.MANUAL,
                            onClick = { onSetLocationMode(LocationMode.MANUAL) },
                            label = { Text("Manual City") }
                        )
                    }

                    if (state.settings.locationMode == LocationMode.AUTO_COARSE) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = state.settings.cityName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            TextButton(onClick = onDetectLocation) { Text("Refresh") }
                        }
                        state.locationStatusMessage?.let { msg ->
                            Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                    } else {
                        Box {
                            OutlinedButton(
                                onClick = { cityMenuExpanded = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("City: ${state.settings.cityName}")
                            }
                            DropdownMenu(
                                expanded = cityMenuExpanded,
                                onDismissRequest = { cityMenuExpanded = false }
                            ) {
                                OfflineCities.presets.forEach { city ->
                                    DropdownMenuItem(
                                        text = { Text(city.name) },
                                        onClick = {
                                            onSelectCity(city)
                                            cityMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Calculation Settings", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)

                    Box {
                        OutlinedButton(
                            onClick = { methodMenuExpanded = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Method: ${state.settings.calculationMethod.displayName}")
                        }
                        DropdownMenu(
                            expanded = methodMenuExpanded,
                            onDismissRequest = { methodMenuExpanded = false }
                        ) {
                            CalculationMethod.entries.forEach { method ->
                                DropdownMenuItem(
                                    text = { Text(method.displayName) },
                                    onClick = {
                                        onSelectMethod(method)
                                        methodMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Box {
                        OutlinedButton(
                            onClick = { asrMenuExpanded = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Asr: ${state.settings.asrMethod.displayName}")
                        }
                        DropdownMenu(
                            expanded = asrMenuExpanded,
                            onDismissRequest = { asrMenuExpanded = false }
                        ) {
                            AsrJuristicMethod.entries.forEach { asr ->
                                DropdownMenuItem(
                                    text = { Text(asr.displayName) },
                                    onClick = {
                                        onSelectAsr(asr)
                                        asrMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Today's Schedule", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    state.prayerTimes.asList().forEach { (name, time) ->
                        val isCurrent = name == currentPrayer
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isCurrent) "${name.displayName} (Current)" else name.displayName,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = time.format(TimeFormatter),
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun PowerTab(
    modifier: Modifier,
    state: MainUiState,
    onSelectPowerMode: (DisplayPowerMode) -> Unit,
    onToggleAutoBrightness: (Boolean) -> Unit,
    onBrightnessChange: (Int) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onTogglePocketMode: (Boolean) -> Unit,
    onToggleSchedule: (Boolean) -> Unit,
    onPickStart: () -> Unit,
    onPickEnd: () -> Unit,
    onOpenServiceNotificationSettings: () -> Unit
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Spacer(Modifier.height(4.dp)) }

        item {
            Card(shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("OLED Battery Saver", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)

                    DisplayPowerMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectPowerMode(mode) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(mode.displayName, style = MaterialTheme.typography.bodyMedium)
                            FilterChip(
                                selected = state.settings.displayPowerMode == mode,
                                onClick = { onSelectPowerMode(mode) },
                                label = { Text(if (state.settings.displayPowerMode == mode) "Active" else "Select") }
                            )
                        }
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto Brightness (Light Sensor)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "Adjusts OLED luminance based on ambient light",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.settings.autoBrightnessEnabled,
                            onCheckedChange = onToggleAutoBrightness
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = if (state.settings.autoBrightnessEnabled) "Manual Brightness (Auto Active)" else "AOD Brightness",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (state.settings.autoBrightnessEnabled) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                        Text("${state.settings.brightnessPercent}%", fontWeight = FontWeight.Medium)
                    }
                    Slider(
                        value = state.settings.brightnessPercent.toFloat(),
                        onValueChange = { onBrightnessChange(it.toInt()) },
                        valueRange = 25f..100f,
                        enabled = !state.settings.autoBrightnessEnabled
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Show Notification Icons", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = state.settings.showNotificationIcons,
                            onCheckedChange = onToggleNotifications
                        )
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenServiceNotificationSettings)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Hide Service Notification", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Turn off the persistent \"Prayer AOD active\" notification channel",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = onOpenServiceNotificationSettings) {
                            Text("Configure")
                        }
                    }
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Pocket Mode & Schedule", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Pocket Mode (Proximity)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("Turns off screen when covered or in pocket", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = state.settings.pocketModeEnabled,
                            onCheckedChange = onTogglePocketMode
                        )
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Active Schedule", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("Auto-sleep outside these hours", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = state.settings.scheduleEnabled,
                            onCheckedChange = onToggleSchedule
                        )
                    }

                    if (state.settings.scheduleEnabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedButton(onClick = onPickStart, modifier = Modifier.weight(1f)) {
                                Text("Start: ${formatMinutes(state.settings.scheduleStartMinutes)}")
                            }
                            OutlinedButton(onClick = onPickEnd, modifier = Modifier.weight(1f)) {
                                Text("End: ${formatMinutes(state.settings.scheduleEndMinutes)}")
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

private fun formatMinutes(totalMinutes: Int): String {
    val h = (totalMinutes / 60).coerceIn(0, 23)
    val m = (totalMinutes % 60).coerceIn(0, 59)
    return String.format(Locale.getDefault(), "%02d:%02d", h, m)
}

private fun showTimePicker(context: Context, initialMinutes: Int, onPicked: (Int) -> Unit) {
    TimePickerDialog(
        context,
        { _, hour, minute -> onPicked(hour * 60 + minute) },
        initialMinutes / 60,
        initialMinutes % 60,
        true
    ).show()
}

private fun openFullScreenIntentSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val intent = Intent(
            Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
            Uri.parse("package:${context.packageName}")
        )
        context.startActivity(intent)
    }
}

private fun openOverlaySettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}")
    )
    context.startActivity(intent)
}

private fun openNotificationListenerSettings(context: Context) {
    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
}

private fun openBatteryOptimizationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    context.startActivity(intent)
}

private fun openAppNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }
    context.startActivity(intent)
}

private fun openServiceNotificationChannelSettings(context: Context) {
    val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        putExtra(Settings.EXTRA_CHANNEL_ID, com.prayertimes.aod.service.AodMonitorService.CHANNEL_ID)
    }
    context.startActivity(intent)
}

private fun performHapticPulse(context: Context, strong: Boolean) {
    runCatching {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return

        if (!vibrator.hasVibrator()) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val effectId = if (strong) VibrationEffect.EFFECT_HEAVY_CLICK else VibrationEffect.EFFECT_CLICK
            vibrator.vibrate(VibrationEffect.createPredefined(effectId))
        } else {
            vibrator.vibrate(VibrationEffect.createOneShot(if (strong) 45L else 25L, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }
}
