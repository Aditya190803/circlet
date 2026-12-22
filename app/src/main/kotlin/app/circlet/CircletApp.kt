package app.circlet

import app.circlet.remind.Reminders
import android.app.Application
import app.circlet.widget.WidgetUpdater

class CircletApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppBootstrap.onApplicationCreate(this)
        WidgetUpdater.start(this)
        Reminders.start(this)
    }
}
