package io.github.barista9409.phone

import android.app.Application
import io.github.barista9409.phone.update.UpdateWorker

class PhoneApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        UpdateWorker.schedule(this)
    }
}
