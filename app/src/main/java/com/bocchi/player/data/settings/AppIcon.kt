package com.bocchi.player.data.settings

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.bocchi.player.R

/**
 * The home-screen icons the user can choose between in Settings.
 *
 * Each one is an `<activity-alias>` in the manifest carrying the launcher intent
 * filter, all pointing at the same MainActivity. Exactly one is enabled at a
 * time, so the app still has one icon, one task and one back stack; switching
 * only changes which alias the launcher lists.
 *
 * The art is the same mark in every variant. Only the tile colour changes, and
 * with it the colour the waves are drawn in, so the contrast stays readable:
 * white on coral, ink on the pale tiles, coral on ink and on white.
 */
enum class AppIcon(
    val alias: String,
    @param:DrawableRes val markRes: Int,
    @param:ColorRes val tileRes: Int,
    @param:StringRes val labelRes: Int,
) {
    CORAL("LauncherCoral", R.drawable.ic_bocchi_mark_white, R.color.ic_launcher_coral, R.string.app_icon_coral),
    VIOLET("LauncherViolet", R.drawable.ic_bocchi_mark_ink, R.color.ic_launcher_violet, R.string.app_icon_violet),
    CYAN("LauncherCyan", R.drawable.ic_bocchi_mark_ink, R.color.ic_launcher_cyan, R.string.app_icon_cyan),
    GREEN("LauncherGreen", R.drawable.ic_bocchi_mark_ink, R.color.ic_launcher_green, R.string.app_icon_green),
    INK("LauncherInk", R.drawable.ic_bocchi_mark_coral, R.color.ic_launcher_ink, R.string.app_icon_ink),
    LIGHT("LauncherLight", R.drawable.ic_bocchi_mark_coral, R.color.ic_launcher_light, R.string.app_icon_light);

    private fun component(context: Context) =
        ComponentName(context.packageName, "${context.packageName}.$alias")

    companion object {
        /**
         * The alias the package manager has enabled. This, not the preference, is
         * the truth: the enabled component is what the launcher draws, and it
         * survives an app update on its own. The preference only mirrors it so
         * the settings row can show which one is on without asking the package
         * manager on every frame.
         */
        fun current(context: Context): AppIcon {
            val pm = context.packageManager
            return entries.firstOrNull {
                pm.getComponentEnabledSetting(it.component(context)) ==
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } ?: CORAL
        }

        /**
         * Enables [icon] before disabling the others, so there is never a moment
         * with no launcher entry at all.
         *
         * DONT_KILL_APP because this is switched from a settings screen the user
         * is standing in, and killing the process there would throw away the
         * sheet they are looking at. Some launchers rebuild their own list when
         * an alias flips and drop the icon for a moment while they do it; that is
         * the launcher's doing, not something this call can prevent, which is why
         * Settings says so in one line before anyone taps.
         */
        fun apply(context: Context, icon: AppIcon) {
            val pm = context.packageManager
            pm.setComponentEnabledSetting(
                icon.component(context),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
            entries.forEach { other ->
                if (other != icon) {
                    pm.setComponentEnabledSetting(
                        other.component(context),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP,
                    )
                }
            }
        }
    }
}
