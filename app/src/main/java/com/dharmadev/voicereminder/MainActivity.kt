package com.dharmadev.voicereminder

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.dharmadev.voicereminder.ui.nav.AppNavHost
import com.dharmadev.voicereminder.ui.theme.VoiceReminderTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Only on a fresh launch: after rotation the back stack (possibly already on the voice screen) is restored.
        val openVoice = savedInstanceState == null && intent?.action == ACTION_VOICE
        setContent {
            VoiceReminderTheme {
                AppNavHost(openVoiceOnStart = openVoice)
            }
        }
    }

    companion object {
        /** Used by the home-screen widget and the launcher shortcut. */
        const val ACTION_VOICE = "com.dharmadev.voicereminder.action.VOICE"

        fun voiceIntent(context: Context): Intent =
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_VOICE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
}
