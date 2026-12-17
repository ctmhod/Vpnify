package be.mygod.vpnhotspot.ui

/**
 * One plain sentence for every way a connection fails.
 *
 * The reasons themselves stay as they are inside PhoneVpn and XrayController, because they also go to the error log.
 * This file only turns the short internal reason into a line a person can read on the screen.
 */
object Messages {
    /** A readable sentence for a check reason, so no code name reaches the screen. */
    fun reason(raw: String): String {
        val r = raw.trim()
        return when {
            r.isEmpty() -> "the server did not answer"
            r.startsWith("the local proxy did not answer") -> "the connection engine is not answering"
            r.startsWith("the server closed the connection") -> "the server closed the connection"
            r.startsWith("the server could not reach the internet") -> "the server could not reach the internet"
            r.startsWith("the server could not connect to") -> "the server could not reach that site"
            r.startsWith("the server did not send any data back") -> "the server sent nothing back"
            r.startsWith("the server did not answer in time") -> "the server did not answer in time"
            r.startsWith("test connection failed") -> "there is no connection to the server at all"
            r.startsWith("the engine did not start") -> "the connection engine did not start"
            r.startsWith("only ") && r.contains("bytes arrived") -> "only part of the data arrived"
            r.startsWith("the data stopped coming") -> "the data stopped coming"
            r.startsWith("web request by name failed") -> "the request inside the tunnel failed"
            r.startsWith("failed (") -> "the attempt failed"
            else -> "something went wrong"
        }
    }
}
