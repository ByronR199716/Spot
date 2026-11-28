package com.marco.nuvox.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

internal enum class LauncherIcon(val label: String, private val alias: String) {
    ORIGINAL("Original", "LauncherOriginal"),
    CINTA("Cinta", "LauncherCinta"),
    ANILLOS("Anillos", "LauncherAnillos"),
    ONDAS("Ondas", "LauncherOndas");

    private fun component(context: Context) = ComponentName(context.packageName, "com.marco.nuvox.$alias")

    companion object {
        fun current(context: Context): LauncherIcon {
            val manager = context.packageManager
            return entries.firstOrNull { icon ->
                manager.getComponentEnabledSetting(icon.component(context)) ==
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } ?: ORIGINAL
        }

        fun select(context: Context, selected: LauncherIcon): Boolean {
            val manager = context.packageManager
            val previous = current(context)
            if (previous == selected) return true
            return runCatching {
                manager.setComponentEnabledSetting(
                    selected.component(context),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
                entries.filter { it != selected }.forEach { icon ->
                    manager.setComponentEnabledSetting(
                        icon.component(context),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }.onFailure {
                runCatching {
                    manager.setComponentEnabledSetting(
                        previous.component(context),
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                        PackageManager.DONT_KILL_APP
                    )
                    manager.setComponentEnabledSetting(
                        selected.component(context),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }.isSuccess
        }
    }
}
