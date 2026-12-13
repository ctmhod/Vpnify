package be.mygod.vpnhotspot.ui

import be.mygod.vpnhotspot.App.Companion.app

/** The few settings this app has. Everything else about the VPN lives in XrayController's own file. */
object AppSettings {

    /** Theme choice: 0 = Auto (follow the phone), 1 = Light, 2 = Dark. */
    var theme: Int
        get() = p.getInt("theme", 0)
        set(v) = p.edit().putInt("theme", v).apply()

    private val p get() = app.pref

    /** Connect once when the app opens. */
    var autoConnect: Boolean
        get() = p.getBoolean("auto_connect", false)
        set(v) = p.edit().putBoolean("auto_connect", v).apply()

    /** Resolver handed to the tunnel. Empty falls back to 8.8.8.8. */
    var dns: String
        get() = p.getString("dns", "8.8.8.8") ?: "8.8.8.8"
        set(v) = p.edit().putString("dns", v).apply()

    /** 0 = System, 1 = Light, 2 = Dark. */
}
