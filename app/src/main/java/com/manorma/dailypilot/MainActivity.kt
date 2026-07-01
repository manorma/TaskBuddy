package com.manorma.dailypilot

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.manorma.dailypilot.ui.navigation.DailyPilotNavHost
import com.manorma.dailypilot.ui.theme.DailyPilotTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DailyPilotTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    DailyPilotNavHost()
                }
            }
        }
    }
}
