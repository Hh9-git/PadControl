package com.padcontrol.app

import android.app.Application
import com.padcontrol.app.data.PadRepository

class PadControlApp : Application() {
    lateinit var repository: PadRepository
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        repository = PadRepository(this)
    }

    companion object {
        @Volatile
        lateinit var instance: PadControlApp
            private set
    }
}
