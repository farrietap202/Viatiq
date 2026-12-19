package com.viatiq.app

import android.app.Application
import com.viatiq.app.data.InvoiceDatabase
import com.viatiq.app.data.PreferencesManager

class ViatiqApp : Application() {
    lateinit var database: InvoiceDatabase
        private set
    lateinit var preferences: PreferencesManager
        private set

    override fun onCreate() {
        super.onCreate()
        database = InvoiceDatabase(this)
        preferences = PreferencesManager(this)
    }
}
