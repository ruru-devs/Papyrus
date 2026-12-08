package com.papyrus.app

import android.content.Context
import com.papyrus.app.audio.VoiceNoteManager
import com.papyrus.app.data.companion.CompanionPackageManager
import com.papyrus.app.data.db.PapyrusDatabase
import com.papyrus.app.data.library.LibraryImporter
import com.papyrus.app.data.prefs.SettingsRepository
import com.papyrus.app.engine.epub.ReadiumEngine
import com.papyrus.app.network.AppsScriptClient
import com.papyrus.app.network.ChatManager
import com.papyrus.app.network.SyncManager

class AppContainer(val context: Context) {
    val db: PapyrusDatabase = PapyrusDatabase.build(context)
    val settings = SettingsRepository(context)
    val companionManager = CompanionPackageManager(context)
    val readiumEngine = ReadiumEngine(context)
    val libraryImporter = LibraryImporter(context, db, companionManager, readiumEngine)
    val appsScriptClient = AppsScriptClient()
    val syncManager = SyncManager(context, db, settings, appsScriptClient)
    val chatManager = ChatManager(db, settings, appsScriptClient)
    val voiceNoteManager = VoiceNoteManager(context)
}
