package app.copycat.daemon

import android.content.Context
import android.content.ContextWrapper
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock

internal class DefaultNetwork(initial: Long?) {
    private var current = initial
    private var transports: Int? = null

    fun available(handle: Long): Boolean {
        if (current == handle) return false
        current = handle
        transports = null
        return true
    }

    fun capabilitiesChanged(handle: Long, caps: NetworkCapabilities): Boolean {
        if (handle != current) return false
        var next = 0
        for (type in trackedTypes) {
            if (caps.hasTransport(type)) next = next or (1 shl type)
        }
        val previous = transports
        transports = next
        return previous != null && previous != next
    }

    fun lost(handle: Long): Boolean {
        if (current != handle) return false
        current = null
        transports = null
        return true
    }

    private val trackedTypes = buildList {
        add(NetworkCapabilities.TRANSPORT_WIFI)
        add(NetworkCapabilities.TRANSPORT_CELLULAR)
        add(NetworkCapabilities.TRANSPORT_VPN)
        add(NetworkCapabilities.TRANSPORT_ETHERNET)
        add(NetworkCapabilities.TRANSPORT_BLUETOOTH)
        add(NetworkCapabilities.TRANSPORT_USB)
        add(NetworkCapabilities.TRANSPORT_WIFI_AWARE)
        add(NetworkCapabilities.TRANSPORT_LOWPAN)
        if (Build.VERSION.SDK_INT >= 34) add(NetworkCapabilities.TRANSPORT_THREAD)
        if (Build.VERSION.SDK_INT >= 35) add(NetworkCapabilities.TRANSPORT_SATELLITE)
    }.toIntArray()
}

internal class NetworkMonitor {
    private val handler = Handler(Looper.getMainLooper())
    private var networkChanged = false
    private var lastSleep = totalSleep()
    private var slept = 0L

    fun start() {
        handler.postDelayed(checkSleep, 2_000)
        try {
            val cm = connectivity()
            val current = DefaultNetwork(cm.activeNetwork?.networkHandle)
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (current.available(network.networkHandle)) scheduleReconnect()
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    if (current.capabilitiesChanged(network.networkHandle, networkCapabilities)) scheduleReconnect()
                }

                override fun onLost(network: Network) {
                    if (current.lost(network.networkHandle)) networkChanged = false
                }
            }, handler)
        } catch (e: Exception) {
            Dlog.p("无法监听默认网络: ${e.cause ?: e}")
        }
    }

    private fun totalSleep() = SystemClock.elapsedRealtime() - SystemClock.uptimeMillis()

    private fun sampleSleep() {
        val now = totalSleep()
        val delta = now - lastSleep
        lastSleep = now
        if (delta >= 30_000) slept += delta
    }

    private val checkSleep = object : Runnable {
        override fun run() {
            sampleSleep()
            if (slept > 0 && !handler.hasCallbacks(dispatch)) debounce()
            handler.postDelayed(this, 2_000)
        }
    }

    private fun scheduleReconnect() {
        networkChanged = true
        debounce()
    }

    private fun debounce() {
        handler.removeCallbacks(dispatch)
        handler.postDelayed(dispatch, 1_500)
    }

    private val dispatch = Runnable {
        sampleSleep()
        if (networkChanged) Native.request("""{"cmd":"networkChanged"}""")
        else if (slept > 0) Native.request("""{"cmd":"resumed","sleptMs":$slept}""")
        networkChanged = false
        slept = 0
    }

    private fun connectivity(): ConnectivityManager {
        val shell = object : ContextWrapper(null) {
            override fun getApplicationContext(): Context = this
            override fun getPackageName() = "com.android.shell"
            override fun getOpPackageName() = packageName
            override fun getAttributionTag(): String? = null
        }
        val sm = Class.forName("android.os.ServiceManager")
        val binder = sm.getMethod("getService", String::class.java).invoke(null, Context.CONNECTIVITY_SERVICE)
        val service = Class.forName("android.net.IConnectivityManager\$Stub")
            .getMethod("asInterface", IBinder::class.java).invoke(null, binder)
        return ConnectivityManager::class.java
            .getConstructor(Context::class.java, Class.forName("android.net.IConnectivityManager"))
            .newInstance(shell, service)
    }
}
