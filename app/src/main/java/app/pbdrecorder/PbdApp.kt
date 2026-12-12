package app.pbdrecorder

import android.app.Application
import app.pbdrecorder.data.Prefs
import app.pbdrecorder.data.Repo
import app.pbdrecorder.sync.SyncManager

class PbdApp : Application() {
    lateinit var repo: Repo
        private set
    lateinit var prefs: Prefs
        private set
    lateinit var sync: SyncManager
        private set

    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        instance = this
        prefs = Prefs(this)
        repo = Repo(this)
        sync = SyncManager(this, repo, prefs)
    }

    companion object {
        lateinit var instance: PbdApp
            private set
    }
}
