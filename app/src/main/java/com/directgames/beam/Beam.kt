package com.directgames.beam

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.directgames.core.Box
import com.directgames.play.BeamActivity

/** The television's side while no game is shown: it can be found and waits. Only while the page for it is open. */
object Beam {
    var receiver: Receiver? = null; private set
    /** What the devices see. */
    var name by mutableStateOf(""); private set
    /** Who is told while a game is shown. */
    @Volatile var screen: BeamActivity? = null
    @Volatile var hello: Triple<String, Int, Int>? = null; private set
    var problem by mutableStateOf<String?>(null)
    private var named: NsdManager.RegistrationListener? = null
    private var used = false

    fun wait(c: Context) {
        if (receiver != null) return
        val app = c.applicationContext
        used = false
        name = Settings.Global.getString(app.contentResolver, Settings.Global.DEVICE_NAME)?.ifEmpty { null } ?: Box.name
        val r = Receiver(app, object : Receiver.Told {
            override fun hello(name: String, width: Int, height: Int) { used = true; hello = Triple(name, width, height); problem = null; BeamActivity.open(app) }
            override fun shows() { screen?.shows() }
            override fun rumble(n: Int, strong: Int, weak: Int, ms: Int) { screen?.rumble(n, strong, weak, ms) }
            override fun times(t: Times) { android.util.Log.i("beam", "$t"); screen?.times(t) }
            override fun over(why: String?) { receiver = null; quiet(app); problem = why; screen?.over(why) }
        })
        receiver = r
        named = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) {}
            override fun onRegistrationFailed(i: NsdServiceInfo, e: Int) { android.util.Log.w("beam", "no name in the network: $e") }
            override fun onServiceUnregistered(i: NsdServiceInfo) {}
            override fun onUnregistrationFailed(i: NsdServiceInfo, e: Int) {}
        }.also { l -> app.getSystemService(NsdManager::class.java).registerService(NsdServiceInfo().apply { serviceName = name; serviceType = Wire.SERVICE; port = r.port }, NsdManager.PROTOCOL_DNS_SD, l) }
        android.util.Log.i("beam", "waits at port ${r.port}")
    }
    private fun quiet(c: Context) { named?.let { runCatching { c.getSystemService(NsdManager::class.java).unregisterService(it) } }; named = null }
    /** The page is left; a game that is shown goes on. */
    fun rest(c: Context) { if (!used) receiver?.close(); quiet(c.applicationContext) }
}
