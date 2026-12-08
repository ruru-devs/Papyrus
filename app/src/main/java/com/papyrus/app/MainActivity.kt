package com.papyrus.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.papyrus.app.model.ReaderPreferences
import com.papyrus.app.model.ThemePreset
import com.papyrus.app.ui.navigation.PapyrusApp
import com.papyrus.app.ui.theme.PapyrusTheme

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as PapyrusApplication).container
        setContent {
            val prefs by container.settings.readerPreferencesFlow.collectAsState(initial = ReaderPreferences())
            val isDark = prefs.themePreset == ThemePreset.AMOLED || prefs.themePreset == ThemePreset.CUSTOM
            PapyrusTheme(darkTheme = isDark) {
                PapyrusApp(container = container)
            }
        }
    }
}
