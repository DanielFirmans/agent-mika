package com.wangzan101.mika.files

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import java.io.File

/** Full access to the phone's shared storage (All files access on Android 11+). */
object ExternalStorage {
    /** True when Mika may read and write any path under the shared storage root. */
    fun isGranted(context: Context): Boolean = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
            runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        else ->
            context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
                context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

    /** The shared storage root, or null when the device has none. */
    fun root(): File? = runCatching { Environment.getExternalStorageDirectory() }
        .getOrNull()?.takeIf { it.isDirectory }

    /** Where to send the user to grant all files access. */
    fun requestIntent(context: Context): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        }

    /** True when [path] is inside the shared storage root (canonical check, blocks symlink escapes). */
    fun contains(path: String): Boolean {
        val root = root()?.canonicalPath ?: return false
        val target = runCatching { File(path).canonicalPath }.getOrNull() ?: return false
        return target == root || target.startsWith(root + File.separator)
    }
}
