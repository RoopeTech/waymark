package com.waymark.meshcore

import android.app.Application
import com.waymark.meshcore.data.WaymarkRepository
import com.waymark.meshcore.meshtastic.MeshtasticRepository
import org.osmdroid.config.Configuration

class WaymarkApplication : Application() {
    lateinit var repository: WaymarkRepository
        private set
    lateinit var meshtasticRepository: MeshtasticRepository
        private set

    override fun onCreate() {
        super.onCreate()
        Configuration.getInstance().userAgentValue = "WaymarkAndroid/1.0"
        repository = WaymarkRepository(this)
        meshtasticRepository = MeshtasticRepository(this)
    }
}
