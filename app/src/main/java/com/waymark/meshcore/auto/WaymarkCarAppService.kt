package com.waymark.meshcore.auto

import android.content.Intent
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.model.*
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.waymark.meshcore.WaymarkApplication
import com.waymark.meshcore.data.WaymarkRepository
import com.waymark.meshcore.meshtastic.MeshtasticRepository
import com.waymark.meshcore.model.ConnectionState
import com.waymark.meshcore.model.NodeType
import com.waymark.meshcore.protocol.MeshCoreProtocol
import com.waymark.meshcore.ui.components.formatDistance
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.merge

class WaymarkCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
    override fun onCreateSession(): Session = WaymarkCarSession()
}

class WaymarkCarSession : Session() {
    override fun onCreateScreen(intent: Intent): Screen {
        val app = carContext.applicationContext as WaymarkApplication
        // Ensure BLE/TCP/USB auto-connect runs even when wired Android Auto launches without MainActivity
        app.repository.autoConnectLastDevice()
        return CarDashboardScreen(carContext, app.repository, app.meshtasticRepository)
    }
}

class CarDashboardScreen(
    carContext: CarContext,
    private val repository: WaymarkRepository,
    private val meshtasticRepo: MeshtasticRepository
) : Screen(carContext) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                scope.launch {
                    merge(
                        repository.connectionState,
                        repository.unreadCounts,
                        repository.contacts,
                        repository.radioStats,
                        meshtasticRepo.connectionState
                    ).collect {
                        invalidate()
                    }
                }
            }

            override fun onDestroy(owner: LifecycleOwner) {
                scope.cancel()
            }
        })
    }

    override fun onGetTemplate(): Template {
        val selfInfo = repository.selfInfo.value
        val connState = repository.connectionState.value
        val batt = repository.batteryInfo.value
        val radioStats = repository.radioStats.value
        val unread = repository.unreadCounts.value.values.sum()
        val contacts = repository.contacts.value
        val meshState = meshtasticRepo.connectionState.value
        val meshNodes = meshtasticRepo.nodes.value

        val listBuilder = ItemList.Builder()

        listBuilder.addItem(
            Row.Builder()
                .setTitle("MeshCore: ${selfInfo.name}")
                .addText(
                    if (connState == ConnectionState.CONNECTED)
                        "%.3f MHz • Batt %d%% • Floor %d dBm".format(
                            selfInfo.radioFreqMhz, batt.percentage, radioStats.noiseFloorDbm
                        )
                    else "Disconnected (tap to reconnect)"
                )
                .setOnClickListener {
                    if (connState != ConnectionState.CONNECTED) {
                        repository.autoConnectLastDevice()
                    }
                }
                .build()
        )

        listBuilder.addItem(
            Row.Builder()
                .setTitle("Chats ($unread unread)")
                .addText("View recent messages & send quick replies")
                .setBrowsable(true)
                .setOnClickListener {
                    screenManager.push(CarChatsScreen(carContext, repository))
                }
                .build()
        )

        listBuilder.addItem(
            Row.Builder()
                .setTitle("Nodes (${contacts.size})")
                .addText("View nearby repeaters & companions")
                .setBrowsable(true)
                .setOnClickListener {
                    screenManager.push(CarNodesScreen(carContext, repository))
                }
                .build()
        )

        listBuilder.addItem(
            Row.Builder()
                .setTitle("Meshtastic")
                .addText(
                    if (meshState == ConnectionState.CONNECTED) "${meshNodes.size} nodes online"
                    else meshState.name
                )
                .build()
        )

        listBuilder.addItem(
            Row.Builder()
                .setTitle("Broadcast Flood Advert")
                .addText("Announce presence on MeshCore")
                .setOnClickListener {
                    repository.sendSelfAdvert(flood = true)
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

class CarChatsScreen(
    carContext: CarContext,
    private val repository: WaymarkRepository
) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val listBuilder = ItemList.Builder()
        val recent = repository.messages.value.takeLast(5).reversed()

        if (recent.isEmpty()) {
            listBuilder.addItem(
                Row.Builder()
                    .setTitle("No messages yet")
                    .addText("Incoming mesh messages will appear here")
                    .build()
            )
        } else {
            recent.forEach { msg ->
                listBuilder.addItem(
                    Row.Builder()
                        .setTitle("${msg.senderName} (${msg.conversationId})")
                        .addText(msg.text)
                        .build()
                )
            }
        }

        // Quick hands-free reply on #Public
        listBuilder.addItem(
            Row.Builder()
                .setTitle("Quick Send to #Public: \"On my way\"")
                .setOnClickListener {
                    repository.sendChannelMessage(0, "On my way")
                    invalidate()
                }
                .build()
        )

        return ListTemplate.Builder()
            .setSingleList(listBuilder.build())
            .setTitle("Mesh Chats")
            .setHeaderAction(Action.BACK)
            .build()
    }
}

class CarNodesScreen(
    carContext: CarContext,
    private val repository: WaymarkRepository
) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val listBuilder = ItemList.Builder()
        val self = repository.selfInfo.value
        val phoneLoc = repository.phoneLocation.value
        val refLat = phoneLoc?.first ?: self.advLat
        val refLon = phoneLoc?.second ?: self.advLon
        val hasRef = refLat != 0.0 || refLon != 0.0
        val imperial = repository.preferences.value.useImperialUnits

        val nodes = repository.contacts.value.filter { !it.isBlocked }.take(6)
        if (nodes.isEmpty()) {
            listBuilder.addItem(
                Row.Builder()
                    .setTitle("No nodes heard yet")
                    .build()
            )
        } else {
            nodes.forEach { c ->
                val tag = when (c.nodeType) {
                    NodeType.REPEATER -> "Repeater"
                    NodeType.ROOM -> "Room"
                    else -> "Companion"
                }
                val dist = if (hasRef && c.hasValidLocation) {
                    formatDistance(MeshCoreProtocol.distanceMeters(refLat, refLon, c.latitude, c.longitude), imperial)
                } else if (c.isFloodPath) "Flood" else "${c.hopCount} hop"
                listBuilder.addItem(
                    Row.Builder()
                        .setTitle(c.name)
                        .addText("$tag • $dist")
                        .build()
                )
            }
        }

        return ListTemplate.Builder()
            .setSingleList(listBuilder.build())
            .setTitle("Nearby Nodes")
            .setHeaderAction(Action.BACK)
            .build()
    }
}
