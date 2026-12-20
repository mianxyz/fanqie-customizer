package io.github.mianxyz.fanqiecustomizer

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager

/** Reads network state from the reading app that supplied the context. */
object HostNetworkState {
    enum class State { PERMISSION_MISSING, DISCONNECTED, METERED, UNMETERED }

    @JvmStatic
    fun decide(permissionGranted: Boolean, connected: Boolean, metered: Boolean): State {
        if (!permissionGranted) return State.PERMISSION_MISSING
        if (!connected) return State.DISCONNECTED
        return if (metered) State.METERED else State.UNMETERED
    }

    // The injected context belongs to the reading app, whose manifest grants this permission.
    // Pulp's own manifest must stay permission-free because this code runs inside that app.
    @JvmStatic
    @SuppressLint("MissingPermission")
    fun read(host: Context?): State {
        if (host == null || host.checkSelfPermission(android.Manifest.permission.ACCESS_NETWORK_STATE)
            != PackageManager.PERMISSION_GRANTED
        ) return State.PERMISSION_MISSING
        val manager = host.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return State.DISCONNECTED
        manager.getActiveNetwork() ?: return State.DISCONNECTED
        return decide(true, true, manager.isActiveNetworkMetered())
    }
}
