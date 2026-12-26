package io.github.vikramma27.railcomet

import android.app.Application
import io.github.vikramma27.railcomet.alerts.Notify
import io.github.vikramma27.railcomet.alerts.Work
import io.github.vikramma27.railcomet.data.Repo

class App : Application() {
    override fun onCreate() { super.onCreate(); Notify.channels(this); Repo.start(this); Work.schedule(this) }
}
