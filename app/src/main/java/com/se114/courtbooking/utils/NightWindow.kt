package com.se114.courtbooking.utils

import android.graphics.Color
import android.widget.ScrollView
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** Keep system icons readable over the night canvas, even in light system mode. */
fun ComponentActivity.enableNightEdgeToEdge() {
    val bars = SystemBarStyle.dark(Color.TRANSPARENT)
    enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
}

/** The form's content owns its spacing. The outer scroll view clears the bars and keyboard. */
fun ScrollView.applyFormInsets() {
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val safeArea = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or
                WindowInsetsCompat.Type.ime()
        )
        view.setPadding(safeArea.left, safeArea.top, safeArea.right, safeArea.bottom)
        insets
    }
}
