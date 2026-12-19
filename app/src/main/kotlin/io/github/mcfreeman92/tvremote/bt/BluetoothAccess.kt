package io.github.mcfreeman92.tvremote.bt

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/** The one runtime permission Bluetooth needs ("Nearby devices"); before Android 12 it is granted at install time. */
object BluetoothAccess {
    /** The permission to ask for, or null if none has to be asked. */
    fun permission(): String? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Manifest.permission.BLUETOOTH_CONNECT else null

    fun granted(context: Context): Boolean =
        permission()?.let { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED } ?: true
}
