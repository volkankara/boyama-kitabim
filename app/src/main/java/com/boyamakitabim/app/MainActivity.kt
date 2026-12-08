package com.boyamakitabim.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.boyamakitabim.app.ui.BookNavHost
import com.boyamakitabim.app.ui.BookTheme
import com.boyamakitabim.app.ui.ConsentGate

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BookTheme {
                ConsentGate { BookNavHost() }
            }
        }
    }
}
