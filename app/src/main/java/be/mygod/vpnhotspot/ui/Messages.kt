package be.mygod.vpnhotspot.ui

/**
 * What the app says on screen: the steps while it connects, and one plain sentence for every way a connection fails.
 *
 * The reasons themselves stay English inside PhoneVpn and XrayController, because they also go to the error log the
 * developer reads. This file is the only place that turns them into words for the person holding the phone.
 */
object Messages {
    /** One clear sentence for a check reason, so no English and no code name reaches the screen. */
    fun reason(raw: String): String {
        val r = raw.trim()
        return when {
            r.isEmpty() -> "السيرفر مردّش"
            r.startsWith("the local proxy did not answer") -> "محرك الاتصال مش بيرد"
            r.startsWith("the server closed the connection") -> "السيرفر قفل الاتصال"
            r.startsWith("the server could not reach the internet") -> "السيرفر مش قادر يوصل للإنترنت"
            r.startsWith("the server could not connect to") -> "السيرفر مش قادر يوصل للموقع المطلوب"
            r.startsWith("the server did not send any data back") -> "السيرفر مردّش بأي بيانات"
            r.startsWith("the server did not answer in time") -> "السيرفر مردّش في الوقت المتوقع"
            r.startsWith("test connection failed") -> "مفيش اتصال بالسيرفر من الأساس"
            r.startsWith("the engine did not start") -> "محرك الاتصال ماشتغلش"
            r.startsWith("only ") && r.contains("bytes arrived") -> "وصل جزء من البيانات بس"
            r.startsWith("the data stopped coming") -> "البيانات وقفت في النص"
            r.startsWith("web request by name failed") -> "الطلب من جوه النفق فشل"
            r.startsWith("failed (") -> "حصل خطأ أثناء المحاولة"
            else -> "حصل خطأ غير متوقع"
        }
    }
}
