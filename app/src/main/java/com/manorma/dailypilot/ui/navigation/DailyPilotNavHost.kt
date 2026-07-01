package com.manorma.dailypilot.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.manorma.dailypilot.ui.assistant.AssistantScreen
import com.manorma.dailypilot.ui.home.HomeScreen
import com.manorma.dailypilot.ui.settings.SettingsScreen
import com.manorma.dailypilot.ui.vision.VisionCaptureScreen

sealed class DailyPilotDestination(val route: String, val label: String, val icon: ImageVector) {
    data object Home : DailyPilotDestination("home", "Tasks", Icons.Default.CheckCircle)
    data object Assistant : DailyPilotDestination("assistant", "Assistant", Icons.Default.Mic)
    data object Vision : DailyPilotDestination("vision", "Scan", Icons.Default.CameraAlt)
    data object Settings : DailyPilotDestination("settings", "Settings", Icons.Default.Settings)

    companion object {
        val all = listOf(Home, Assistant, Vision, Settings)
    }
}

@Composable
fun DailyPilotNavHost(navController: NavHostController = rememberNavController()) {
    Scaffold(
        bottomBar = { DailyPilotBottomBar(navController) },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = DailyPilotDestination.Home.route,
            modifier = Modifier.padding(bottom = padding.calculateBottomPadding()),
        ) {
            composable(DailyPilotDestination.Home.route) { HomeScreen() }
            composable(DailyPilotDestination.Assistant.route) { AssistantScreen() }
            composable(DailyPilotDestination.Vision.route) { VisionCaptureScreen() }
            composable(DailyPilotDestination.Settings.route) { SettingsScreen() }
        }
    }
}

@Composable
private fun DailyPilotBottomBar(navController: NavHostController) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    NavigationBar {
        DailyPilotDestination.all.forEach { destination ->
            val selected = currentDestination?.hierarchy?.any { it.route == destination.route } == true
            NavigationBarItem(
                selected = selected,
                onClick = {
                    navController.navigate(destination.route) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                icon = { Icon(destination.icon, contentDescription = destination.label) },
                label = { Text(destination.label) },
            )
        }
    }
}
