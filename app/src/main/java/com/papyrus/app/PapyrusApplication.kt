package com.papyrus.app

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class PapyrusApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        container = AppContainer(applicationContext)
    }
}
