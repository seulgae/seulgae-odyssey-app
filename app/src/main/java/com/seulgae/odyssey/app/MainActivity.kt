package com.seulgae.odyssey.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.seulgae.odyssey.app.ui.OdysseyNavHost
import com.seulgae.odyssey.app.ui.theme.OdysseyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OdysseyTheme {
                OdysseyNavHost()
            }
        }
    }
}
