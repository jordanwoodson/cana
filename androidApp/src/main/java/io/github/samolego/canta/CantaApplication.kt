package io.github.samolego.canta

import android.app.Application
import android.content.Context
import io.github.samolego.canta.ops.CanaServices

class CantaApplication : Application() {

    // Before the content providers start, so everything in this process sees the build's own id.
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        CanaPackage.name = base.packageName
    }

    override fun onCreate() {
        super.onCreate()
        CanaServices.initialize(applicationContext)
    }
}
