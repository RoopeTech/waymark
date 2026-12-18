package com.cairn.meshcore.auto

import android.content.Intent
import androidx.car.app.CarAppService
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.model.*
import androidx.car.app.validation.HostValidator
import com.cairn.meshcore.CairnApplication
import com.cairn.meshcore.model.ConnectionState

class CairnCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
    override fun onCreateSession(): Session = CairnCarSession()
}

class CairnCarSession : Session() {
    override fun onCreateScreen(intent: Intent): Screen {
        val repo = (carContext.applicationContext as CairnApplication).repository
        return CarDashboardScreen(carContext, repo)
    }
}

class CarDashboardScreen(
    carContext: androidx.car.app.CarContext,
    private val repository: com.cairn.meshcore.data.CairnRepository
) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val selfInfo = repository.selfInfo.value
        val connState = repository.connectionState.value
        val radioStats = repository.radioStats.value
        val unread = repository.unreadCounts.value.values.sum()
        val contacts = repository.contacts.value

        val listBuilder = ItemList.Builder()

        listBuilder.addItem(
            Row.Builder()
                .setTitle("Radio: ${selfInfo.name}")
                .addText(
                    if (connState == ConnectionState.CONNECTED)
                        "%.3f MHz • SF%d • Floor %d dBm".format(
                            selfInfo.radioFreqMhz, selfInfo.radioSf, radioStats.noiseFloorDbm
                        )
                    else "Disconnected"
                )
                .build()
        )

        listBuilder.addItem(
            Row.Builder()
                .setTitle("Unread Messages: $unread")
                .addText("${contacts.size} nodes on mesh")
                .build()
        )

        listBuilder.addItem(
            Row.Builder()
                .setTitle("Broadcast Flood Advert")
                .addText("Tap to announce presence on mesh")
                .setOnClickListener {
                    repository.sendSelfAdvert(flood = true)
                    invalidate()
                }
                .build()
        )

        return ListTemplate.Builder()
            .setSingleList(listBuilder.build())
            .setTitle("Waymark Off-Grid Mesh")
            .setHeaderAction(Action.APP_ICON)
            .build()
    }
}
