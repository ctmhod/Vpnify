package be.mygod.vpnhotspot.ui

import be.mygod.vpnhotspot.App.Companion.app

/** The few settings this app has. Everything else about the VPN lives in XrayController's own file. */
object AppSettings {
    private val p get() = app.pref

    /** Connect once when the app opens. */
    var autoConnect: Boolean
        get() = p.getBoolean("auto_connect", false)
        set(v) = p.edit().putBoolean("auto_connect", v).apply()

    /** 0 = System, 1 = Light, 2 = Dark. */
    var theme: Int
        get() = p.getInt("theme", 0)
        set(v) = p.edit().putInt("theme", v).apply()
}
