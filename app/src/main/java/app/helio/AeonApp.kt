package app.helio

import android.app.Application

class AeonApp : Application() {
    override fun onCreate() { super.onCreate(); AppLog.init(this) }
}
