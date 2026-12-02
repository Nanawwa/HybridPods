package com.nanawwa.hybridpods.ui.components

import androidx.compose.ui.graphics.vector.ImageVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.icon.extended.Months
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.icon.extended.Settings

/**
 * The Miuix icons the shared shell (navigation bar, pickers, debug page) draws, kept behind
 * one name so the call sites do not care which icon set Miuix ships them in.
 */
internal object SymbolIcons {
    val Settings: ImageVector get() = MiuixIcons.Settings
    val Back: ImageVector get() = MiuixIcons.Back
    val Delete: ImageVector get() = MiuixIcons.Delete
    val Close: ImageVector get() = MiuixIcons.Close
    val Add: ImageVector get() = MiuixIcons.Add
    val Edit: ImageVector get() = MiuixIcons.Edit
    val Months: ImageVector get() = MiuixIcons.Months
    val Refresh: ImageVector get() = MiuixIcons.Refresh
}
