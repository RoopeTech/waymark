package com.cairn.meshcore

import android.app.Application
import com.cairn.meshcore.data.CairnRepository
import com.cairn.meshcore.meshtastic.MeshtasticRepository
import org.osmdroid.config.Configuration

class CairnApplication : Application() {
    lateinit var repository: CairnRepository
        private set
    lateinit var meshtasticRepository: MeshtasticRepository
        private set

    override fun onCreate() {
        super.onCreate()
        Configuration.getInstance().userAgentValue = "WaymarkAndroid/1.0"
        repository = CairnRepository(this)
        meshtasticRepository = MeshtasticRepository(this)
    }
}
