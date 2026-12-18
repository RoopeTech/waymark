package com.cairn.meshcore

import android.app.Application
import com.cairn.meshcore.data.CairnRepository
import org.osmdroid.config.Configuration

class CairnApplication : Application() {
    lateinit var repository: CairnRepository
        private set

    override fun onCreate() {
        super.onCreate()
        Configuration.getInstance().userAgentValue = "WaymarkAndroid/1.0"
        repository = CairnRepository(this)
    }
}
