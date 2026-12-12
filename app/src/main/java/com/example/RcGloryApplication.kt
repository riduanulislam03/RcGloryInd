package com.example

import android.app.Application
import com.example.core.NetworkOptimizer
import com.example.core.UpdateManager
import com.example.data.RcGloryStorage
import com.example.engine.AccountGenerator
import com.example.engine.ClanApiClient
import com.example.engine.RcGloryEngine
import com.example.engine.UdpMatchRunner

class RcGloryApplication : Application() {
    val networkOptimizer: NetworkOptimizer by lazy { NetworkOptimizer(this) }
    val storage: RcGloryStorage by lazy { RcGloryStorage(this) }
    val accountGenerator: AccountGenerator by lazy { AccountGenerator(networkOptimizer) }
    val clanApi: ClanApiClient by lazy { ClanApiClient(networkOptimizer, storage) }
    val udpMatchRunner: UdpMatchRunner by lazy { UdpMatchRunner(networkOptimizer) }
    val updateManager: UpdateManager by lazy { UpdateManager(this, networkOptimizer) }
    val engine: RcGloryEngine by lazy {
        RcGloryEngine(
            networkOptimizer = networkOptimizer,
            storage = storage,
            accountGenerator = accountGenerator,
            clanApi = clanApi,
            udpRunner = udpMatchRunner
        )
    }

    override fun onCreate() {
        super.onCreate()
        updateManager.startPeriodicChecks()
    }

    override fun onTerminate() {
        networkOptimizer.destroy()
        super.onTerminate()
    }
}
