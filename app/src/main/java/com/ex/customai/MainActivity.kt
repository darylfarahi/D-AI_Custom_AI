package com.ex.customai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.ex.customai.presentation.navigation.DaiNavigation
import com.ex.customai.presentation.theme.DaiTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            DaiTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    DaiNavigation()
                }
            }
        }
    }
}
