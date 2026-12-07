package app.il2patch.ui.theme

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.ColorInt

/** Snackbar colours: dark background in light mode, light background in dark mode. */
object Il2PatchTheme {
    private fun isNight(ctx: Context): Boolean =
        (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    @ColorInt fun snackbarBackground(ctx: Context): Int =
        if (isNight(ctx)) android.graphics.Color.parseColor("#E6E0E9") else android.graphics.Color.parseColor("#1C1B1F")
    @ColorInt fun snackbarText(ctx: Context): Int =
        if (isNight(ctx)) android.graphics.Color.parseColor("#1C1B1F") else android.graphics.Color.parseColor("#FFFFFF")
    @ColorInt fun snackbarAction(ctx: Context): Int =
        if (isNight(ctx)) android.graphics.Color.parseColor("#6750A4") else android.graphics.Color.parseColor("#D0BCFF")
}
