package com.dharmadev.voicereminder.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.dharmadev.voicereminder.ui.edit.ReminderEditScreen
import com.dharmadev.voicereminder.ui.list.ReminderListScreen
import com.dharmadev.voicereminder.ui.settings.SettingsScreen
import com.dharmadev.voicereminder.ui.voice.VoiceInputScreen

object Routes {
    const val LIST = "reminders"
    const val SETTINGS = "settings"
    const val VOICE = "voice"
    const val ARG_ID = "id"
    const val ARG_FROM_VOICE = "fromVoice"
    const val NO_ID = -1L
    const val EDIT_PATTERN = "edit?$ARG_ID={$ARG_ID}&$ARG_FROM_VOICE={$ARG_FROM_VOICE}"

    fun edit(id: Long? = null, fromVoice: Boolean = false) = "edit?$ARG_ID=${id ?: NO_ID}&$ARG_FROM_VOICE=$fromVoice"
}

/**
 * @param openVoiceOnStart true when launched from the widget or launcher shortcut: opens the voice screen on top of
 * the list, so Back returns to the list. Listening still waits for the user to tap the microphone.
 */
@Composable
fun AppNavHost(openVoiceOnStart: Boolean = false) {
    val nav = rememberNavController()
    LaunchedEffect(openVoiceOnStart) {
        if (openVoiceOnStart) nav.navigate(Routes.VOICE)
    }
    NavHost(navController = nav, startDestination = Routes.LIST) {
        composable(Routes.LIST) {
            ReminderListScreen(
                onSpeak = { nav.navigate(Routes.VOICE) },
                onAddReminder = { nav.navigate(Routes.edit()) },
                onOpenReminder = { id -> nav.navigate(Routes.edit(id)) },
                onOpenSettings = { nav.navigate(Routes.SETTINGS) },
            )
        }
        composable(Routes.VOICE) {
            VoiceInputScreen(
                onClose = { nav.popBackStack() },
                onRecognised = { nav.navigate(Routes.edit(fromVoice = true)) },
            )
        }
        composable(
            route = Routes.EDIT_PATTERN,
            arguments = listOf(
                navArgument(Routes.ARG_ID) {
                    type = NavType.LongType
                    defaultValue = Routes.NO_ID
                },
                navArgument(Routes.ARG_FROM_VOICE) {
                    type = NavType.BoolType
                    defaultValue = false
                },
            ),
        ) {
            ReminderEditScreen(
                // After saving (or cancelling) go back to the list, skipping the voice screen.
                onDone = { nav.popBackStack(Routes.LIST, inclusive = false) },
                onRetryVoice = { nav.popBackStack() },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(onBack = { nav.popBackStack() })
        }
    }
}
