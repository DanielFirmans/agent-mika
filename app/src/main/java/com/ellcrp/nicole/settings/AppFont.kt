package com.ellcrp.nicole.settings

/** Application typeface choice. */
enum class AppFont {
    Device,
    GoogleSans,
    Custom;

    companion object {
        fun parse(raw: String?): AppFont = entries.firstOrNull { it.name == raw } ?: Device
    }
}
