package io.github.samolego.canta

import android.app.Application
import io.github.samolego.canta.ops.CanaServices

class CantaApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        CanaServices.initialize(applicationContext)
    }
}
