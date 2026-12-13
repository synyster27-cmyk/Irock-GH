package com.memelab.editor

import android.app.Application

class AvaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AvaDiagnostics.initialize(this)
    }
}
