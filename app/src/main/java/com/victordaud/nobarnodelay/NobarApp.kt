package com.victordaud.nobarnodelay

import android.app.Application
import com.victordaud.nobarnodelay.di.appModule
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin

class NobarApp : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidLogger()
            androidContext(this@NobarApp) // `this@NobarApp`: the Application, not the Koin builder lambda's receiver.
            modules(appModule)
        }
    }
}
