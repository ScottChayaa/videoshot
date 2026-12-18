package com.xenyaa.videoshot.hd

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.PowerManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** 背景補圖要看的手機狀態（規格第七節：第 2、3 級要有網路、不是省電模式） */
interface HdConditions {
    fun online(): Boolean
    fun powerSave(): Boolean

    /** 網路或省電模式變了 */
    val changes: Flow<Unit>
}

/** 手機的網路與省電模式：有網路（Wi-Fi 與行動網路都算）、不是省電模式才做背景補圖 */
class AndroidHdConditions(private val context: Context) : HdConditions {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val pm = context.getSystemService(PowerManager::class.java)

    override fun online(): Boolean =
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

    override fun powerSave(): Boolean = pm.isPowerSaveMode

    override val changes: Flow<Unit> = callbackFlow {
        val network = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(Unit)
            }

            override fun onLost(network: Network) {
                trySend(Unit)
            }
        }
        val power = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(Unit)
            }
        }
        cm.registerDefaultNetworkCallback(network)
        ContextCompat.registerReceiver(
            context, power, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        awaitClose {
            cm.unregisterNetworkCallback(network)
            context.unregisterReceiver(power)
        }
    }
}
