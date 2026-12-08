package com.papyrus.app

import android.content.Context
import com.papyrus.app.audio.VoiceNoteManager
import com.papyrus.app.data.companion.CompanionPackageManager
import com.papyrus.app.data.db.PapyrusDatabase
import com.papyrus.app.data.library.LibraryImporter
import com.papyrus.app.data.prefs.SettingsRepository
import com.papyrus.app.engine.dictionary.DictionaryEngine
import com.papyrus.app.engine.epub.ReadiumEngine
import com.papyrus.app.network.AppsScriptClient
import com.papyrus.app.network.ChatManager
import com.papyrus.app.network.SyncManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class AppContainer(val context: Context) {
    companion object {
        const val DEFAULT_SERVER_URL =
            "https://script.google.com/macros/s/AKfycbyt-X9Z7QIhIV5SIGa0yP95v706DYxgoScxh-vx_biHK6i_Suuy4THupT5efTjILLD7/exec"
    }

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val db: PapyrusDatabase = PapyrusDatabase.build(context)
    val settings = SettingsRepository(context)
    val companionManager = CompanionPackageManager(context)
    val readiumEngine = ReadiumEngine(context)
    val libraryImporter = LibraryImporter(context, db, companionManager, readiumEngine)
    val appsScriptClient = AppsScriptClient()
    val syncManager = SyncManager(context, db, settings, appsScriptClient)
    val chatManager = ChatManager(db, settings, appsScriptClient)
    val voiceNoteManager = VoiceNoteManager(context)

    init {
        DictionaryEngine.init(context)
    }
}
