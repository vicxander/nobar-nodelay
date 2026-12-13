package com.victordaud.nobarnodelay

import android.app.Application
import com.victordaud.nobarnodelay.di.appModule
import com.victordaud.shared.di.sharedModule
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin

class NobarApp : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidLogger()
            androidContext(this@NobarApp)
            modules(sharedModule, appModule)
        }
    }
}
