package com.prayertimes.aod

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.prayertimes.aod.data.AodPreferences
import com.prayertimes.aod.service.AodMonitorService
import com.prayertimes.aod.ui.main.MainScreen
import com.prayertimes.aod.ui.theme.PrayerAODTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()
        setContent {
            PrayerAODTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MainScreen()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Re-sync service on every resume in case OEM battery manager stopped it
        if (AodPreferences.getInstance(this).settings.value.aodEnabled) {
            AodMonitorService.syncServiceState(this, true)
        }
    }
}
