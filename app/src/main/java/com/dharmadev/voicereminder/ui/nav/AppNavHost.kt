package com.dharmadev.voicereminder.ui.nav

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.dharmadev.voicereminder.ui.edit.ReminderEditScreen
import com.dharmadev.voicereminder.ui.list.ReminderListScreen
import com.dharmadev.voicereminder.ui.settings.SettingsScreen

object Routes {
    const val LIST = "reminders"
    const val SETTINGS = "settings"
    const val ARG_ID = "id"
    const val NO_ID = -1L
    const val EDIT_PATTERN = "edit?$ARG_ID={$ARG_ID}"

    fun edit(id: Long? = null) = "edit?$ARG_ID=${id ?: NO_ID}"
}

@Composable
fun AppNavHost() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = Routes.LIST) {
        composable(Routes.LIST) {
            ReminderListScreen(
                onAddReminder = { nav.navigate(Routes.edit()) },
                onOpenReminder = { id -> nav.navigate(Routes.edit(id)) },
                onOpenSettings = { nav.navigate(Routes.SETTINGS) },
            )
        }
        composable(
            route = Routes.EDIT_PATTERN,
            arguments = listOf(
                navArgument(Routes.ARG_ID) {
                    type = NavType.LongType
                    defaultValue = Routes.NO_ID
                },
            ),
        ) {
            ReminderEditScreen(onDone = { nav.popBackStack() })
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(onBack = { nav.popBackStack() })
        }
    }
}
