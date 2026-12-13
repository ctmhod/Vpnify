package be.mygod.vpnhotspot

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import be.mygod.vpnhotspot.util.AppLog
import timber.log.Timber

/** Vpnify: only the VPN. The engine, the link parser and the tunnel service are Routify's own code. */
class App : Application() {
    companion object {
        @SuppressLint("StaticFieldLeak")
        lateinit var app: App
    }

    override fun attachBaseContext(base: Context?) {
        super.attachBaseContext(base)
        app = this
        AppLog.install()
        Timber.plant(object : Timber.DebugTree() {
            @SuppressLint("LogNotTimber")
            override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
                if (t == null) {
                    if (priority != android.util.Log.DEBUG || BuildConfig.DEBUG) android.util.Log.println(priority, tag, message)
                } else if (priority >= android.util.Log.WARN || priority == android.util.Log.DEBUG) android.util.Log.println(priority, tag, message)
            }
        })
    }

    /** Small settings of this app. The VPN settings live in XrayController's own file, as in Routify. */
    val pref: SharedPreferences by lazy { getSharedPreferences("vpnify", MODE_PRIVATE) }
}
