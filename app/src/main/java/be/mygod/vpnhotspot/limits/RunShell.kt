package be.mygod.vpnhotspot.limits

/** A shell command for the root session. Vpnify has no root session, so this is only a placeholder type. */
data class RunShell(val script: String)

/** Routify counts and limits the devices it shares with. Vpnify shares with nobody, so there is nothing to enforce. */
object LimitsEnforcer {
    fun ensureRunning() { }
}
