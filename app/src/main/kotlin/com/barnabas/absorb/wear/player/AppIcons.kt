package com.barnabas.absorb.wear.player

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log

/**
 * The app icon colors, matching the phone's. Each is its own launcher entry
 * (an Icon* alias of MainActivity); the one picked on the phone is turned on
 * and the rest off. Keep the ids in step with Absorb's
 * lib/utils/app_icon_palette.dart.
 */
object AppIcons {
    private const val TAG = "AppIcons"
    private val ids = listOf(
        "classic", "light", "teal", "blue", "sky", "purple", "pink", "red", "orange", "yellow", "green",
    )

    // The aliases' class names come from the namespace, which stays the same
    // in the dev build even though its package name doesn't.
    private fun alias(context: Context, id: String) = ComponentName(
        context.packageName,
        "com.barnabas.absorb.wear.Icon" + id.replaceFirstChar { it.uppercase() },
    )

    private fun isOn(context: Context, id: String): Boolean =
        when (context.packageManager.getComponentEnabledSetting(alias(context, id))) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> id == "classic"
            else -> false
        }

    private fun current(context: Context): String = ids.firstOrNull { isOn(context, it) } ?: "classic"

    /** Shows the icon picked on the phone. The new one goes on before the others come off. */
    fun adopt(context: Context, id: String?) {
        if (id.isNullOrEmpty() || id !in ids || id == current(context)) return
        val pm = context.packageManager
        try {
            pm.setComponentEnabledSetting(
                alias(context, id),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
            for (other in ids) {
                if (other == id) continue
                pm.setComponentEnabledSetting(
                    alias(context, other),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
            Log.i(TAG, "now showing the $id icon, as on the phone")
        } catch (e: Exception) {
            Log.w(TAG, "switching to the $id icon failed", e)
        }
    }
}
