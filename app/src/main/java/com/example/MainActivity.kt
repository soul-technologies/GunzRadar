package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import com.example.ui.navigation.GunzRadarRoot
import dagger.hilt.android.AndroidEntryPoint

/**
 * Main launcher activity for GunzRadar.
 *
 * Annotated with [AndroidEntryPoint] for Hilt injection and configured with
 * edge-to-edge rendering and adaptive WindowSizeClass calculation.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

  @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      val windowSizeClass = calculateWindowSizeClass(this)
      GunzRadarRoot(widthSizeClass = windowSizeClass.widthSizeClass)
    }
  }
}
