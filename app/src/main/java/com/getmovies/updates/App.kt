package com.getmovies.updates

import android.app.Application
import kotlin.concurrent.thread

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Images.init(this)
        Notifier.createChannels(this)
        thread { Images.trimDisk() }
    }
}
