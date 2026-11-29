package io.github.barista9409.phone

import android.app.Application
import io.github.barista9409.phone.update.UpdateWorker

class PhoneApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        // アプリが落ちたり止められたりしたあとに、前の着信・通話中の通知が残らないようにする。
        // 本当に通話中なら、システムがすぐ onCallAdded を呼ぶので出し直される
        Notifications.cancel(this, Notifications.ID_CALL)
        UpdateWorker.schedule(this)
        Thread { io.github.barista9409.phone.recording.RecordingStore.migrateOld(this) }.start()
    }
}
