package com.music.sorae

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/** The two official Sorae launcher icons. Keep the existing aliases for upgrades. */
enum class AppIcon(val alias: String, val iconRes: Int, val label: String) {
    Default("LauncherDefault", R.mipmap.ic_launcher, "Default"),
    Mono("LauncherMonochrome", R.mipmap.ic_mono, "Mono");

    private fun component(context: Context) =
        ComponentName(context.packageName, "com.music.sorae.$alias")

    companion object {
        private fun declared(context: Context, icon: AppIcon): Boolean = try {
            @Suppress("DEPRECATION")
            context.packageManager.getActivityInfo(
                icon.component(context), PackageManager.MATCH_DISABLED_COMPONENTS,
            )
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }

        /** TV reuses phone sources but does not declare the phone launcher aliases. */
        fun available(context: Context): Boolean = entries.all { declared(context, it) }

        private fun enabled(context: Context, icon: AppIcon): Boolean {
            val pm = context.packageManager
            return when (pm.getComponentEnabledSetting(icon.component(context))) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == Default
                else -> false
            }
        }

        fun current(context: Context): AppIcon {
            if (!available(context)) return Default
            // Prefer the explicit alternate selection if both entries are enabled.
            return if (enabled(context, Mono)) Mono else Default
        }

        /** Repair upgrades from retired aliases, whose old selection disabled Default. */
        fun ensureAvailable(context: Context) {
            if (!available(context)) return
            val active = entries.filter { enabled(context, it) }
            if (active.size != 1) apply(context, current(context))
        }

        /** Enable the chosen entry first, then disable the other. */
        fun apply(context: Context, icon: AppIcon) {
            if (!available(context)) return
            val pm = context.packageManager
            if (!enabled(context, icon)) {
                pm.setComponentEnabledSetting(
                    icon.component(context),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
            entries.filter { it != icon && enabled(context, it) }.forEach {
                pm.setComponentEnabledSetting(
                    it.component(context),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
    }
}

/** Repairs launcher accessibility immediately after updating from a retired icon. */
class AppIconUpgradeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            AppIcon.ensureAvailable(context)
        }
    }
}
