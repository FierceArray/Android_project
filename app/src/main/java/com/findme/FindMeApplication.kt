package com.findme

import android.app.Application
import com.findme.di.AppGraph
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class FindMeApplication : Application() {
    val graph by lazy { AppGraph(this) }

    override fun onCreate() {
        super.onCreate()
        createOperationsChannel(this)
        BackgroundSyncScheduler.schedulePeriodicCatalogSync(this)
    }
}