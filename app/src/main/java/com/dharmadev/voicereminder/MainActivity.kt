package com.dharmadev.voicereminder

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
        setContent {
            VoiceReminderTheme {
                AppNavHost()
            }
        }
    }
}
