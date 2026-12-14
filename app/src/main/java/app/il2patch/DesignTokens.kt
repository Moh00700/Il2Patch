package app.il2patch

/**
 * One place for the sizes the whole UI shares. Change a value here and every screen that uses it follows.
 * Colours and fonts live in UiStyle.kt; these are the plain numbers.
 */
internal object Ui {
    // Corner radius (dp)
    const val R_CARD = 24      // big cards
    const val R_FIELD = 14     // outlined boxes, buttons in dialogs, info blocks
    const val R_CONTROL = 12   // icon buttons, small tiles
    const val R_SMALL = 10     // compact buttons
    const val R_PILL = 20      // pills and chips

    // Spacing (dp)
    const val SIDE_PAGE = 20     // page and card side padding
    const val SIDE_DIALOG = 22   // dialog content side padding
    const val BLOCK_H = 14       // outlined info blocks: side padding
    const val BLOCK_V = 12       // outlined info blocks: top / bottom padding

    // Text (sp)
    const val TEXT_TITLE = 22f
    const val TEXT_BODY = 13.5f
    const val TEXT_SMALL = 12.5f
    const val TEXT_MONO = 13f
}

/** Display switches read by plain View extensions (set from MainActivity.onCreate and Settings). */
internal object UiFlags {
    @JvmField var noAnim = false
}
