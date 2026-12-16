package app.il2patch

object Support {
    /** Your Ko-fi page, e.g. "https://ko-fi.com/yourname". While this is empty the Support card is hidden. */
    const val KOFI_URL = "https://ko-fi.com/moh007"
    fun enabled(): Boolean = KOFI_URL.startsWith("https://")
}
