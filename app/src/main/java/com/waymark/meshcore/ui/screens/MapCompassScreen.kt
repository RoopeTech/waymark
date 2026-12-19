package com.waymark.meshcore.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.waymark.meshcore.data.WaymarkRepository
import com.waymark.meshcore.model.Contact
import com.waymark.meshcore.protocol.MeshCoreProtocol
import com.waymark.meshcore.ui.components.WaymarkCard
import com.waymark.meshcore.ui.components.formatDistance
import com.waymark.meshcore.ui.theme.LocalWaymarkPalette
import org.osmdroid.tileprovider.cachemanager.CacheManager
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import kotlin.math.cos
import kotlin.math.sin

enum class MapStyle(val label: String) {
    STANDARD("Standard"),
    SATELLITE("Satellite"),
    TOPO("Topo")
}

private val ESRI_SATELLITE = object : OnlineTileSourceBase(
    "EsriWorldImagery", 0, 18, 256, ".jpg",
    arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/")
) {
    override fun getTileURLString(pMapTileIndex: Long): String =
        "$baseUrl${MapTileIndex.getZoom(pMapTileIndex)}/${MapTileIndex.getY(pMapTileIndex)}/${MapTileIndex.getX(pMapTileIndex)}"
}

@Composable
fun MapCompassScreen(
    repository: WaymarkRepository,
    initialCompassTargetKey: String? = null
) {
    val p = LocalWaymarkPalette.current
    val context = LocalContext.current
    val contacts by repository.contacts.collectAsState()
    val selfInfo by repository.selfInfo.collectAsState()
    val phoneLoc by repository.phoneLocation.collectAsState()
    val prefs by repository.preferences.collectAsState()
    val isRecordingTrip by repository.isRecordingTrip.collectAsState()
    val activeTripPoints by repository.activeTripPoints.collectAsState()
    val trips by repository.trips.collectAsState()

    var showCompassHud by remember(initialCompassTargetKey) { mutableStateOf(initialCompassTargetKey != null) }
    var targetContactKey by remember(initialCompassTargetKey) { mutableStateOf(initialCompassTargetKey) }
    var mapStyle by remember { mutableStateOf(MapStyle.STANDARD) }
    var mapViewRef by remember { mutableStateOf<MapView?>(null) }
    var downloadStatus by remember { mutableStateOf<String?>(null) }
    var showOfflineMaps by remember { mutableStateOf(false) }

    val locPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.any { it }) {
            repository.startLocationUpdates()
        }
    }

    LaunchedEffect(Unit) {
        locPermLauncher.launch(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        )
    }

    val myLat = phoneLoc?.first ?: if (selfInfo.advLat != 0.0) selfInfo.advLat else 47.6062
    val myLon = phoneLoc?.second ?: if (selfInfo.advLon != 0.0) selfInfo.advLon else -122.3321
    val targetContact = contacts.firstOrNull { it.publicKeyHex == targetContactKey && it.hasValidLocation }
        ?: contacts.firstOrNull { it.hasValidLocation }

    Box(modifier = Modifier.fillMaxSize().background(p.bg)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                MapView(ctx).apply {
                    setMultiTouchControls(true)
                    controller.setZoom(12.5)
                    controller.setCenter(GeoPoint(myLat, myLon))
                    mapViewRef = this
                }
            },
            update = { map ->
                map.setTileSource(
                    when (mapStyle) {
                        MapStyle.STANDARD -> TileSourceFactory.MAPNIK
                        MapStyle.SATELLITE -> ESRI_SATELLITE
                        MapStyle.TOPO -> TileSourceFactory.OpenTopo
                    }
                )
                map.overlays.clear()

                // Self marker
                val selfMarker = Marker(map).apply {
                    position = GeoPoint(myLat, myLon)
                    title = selfInfo.name
                    snippet = "You (${MeshCoreProtocol.toMaidenhead(myLat, myLon)})"
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                }
                map.overlays.add(selfMarker)

                // Node markers + path lines
                contacts.filter { it.hasValidLocation && !it.isBlocked }.forEach { c ->
                    val pt = GeoPoint(c.latitude, c.longitude)
                    val m = Marker(map).apply {
                        position = pt
                        title = c.name
                        snippet = "${c.nodeType.label} • ${if (c.isFloodPath) "Flood" else "${c.hopCount} hop"}"
                        setOnMarkerClickListener { marker, _ ->
                            targetContactKey = c.publicKeyHex
                            marker.showInfoWindow()
                            true
                        }
                    }
                    map.overlays.add(m)

                    if (!c.isFloodPath && c.hopCount >= 0) {
                        val line = Polyline().apply {
                            addPoint(GeoPoint(myLat, myLon))
                            addPoint(pt)
                            outlinePaint.color = AndroidColor.argb(140, 46, 230, 166)
                            outlinePaint.strokeWidth = 4f
                        }
                        map.overlays.add(line)
                    }
                }

                // Active Trip Trail
                if (activeTripPoints.size >= 2) {
                    val trail = Polyline().apply {
                        activeTripPoints.forEach { addPoint(GeoPoint(it.lat, it.lon)) }
                        outlinePaint.color = AndroidColor.argb(230, 255, 176, 32)
                        outlinePaint.strokeWidth = 8f
                    }
                    map.overlays.add(trail)
                }
                map.invalidate()
            }
        )

        // Top-Right Controls
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SmallFloatingActionButton(
                onClick = { showCompassHud = !showCompassHud },
                containerColor = if (showCompassHud) p.accent else p.surface,
                contentColor = if (showCompassHud) p.bg else p.textPrimary
            ) {
                Icon(Icons.Default.Explore, contentDescription = "Compass HUD")
            }
            SmallFloatingActionButton(
                onClick = {
                    if (isRecordingTrip) repository.stopTrip() else repository.startTrip()
                },
                containerColor = if (isRecordingTrip) p.danger else p.surface,
                contentColor = if (isRecordingTrip) p.bg else p.warning
            ) {
                Icon(
                    if (isRecordingTrip) Icons.Default.Stop else Icons.Default.DirectionsWalk,
                    contentDescription = if (isRecordingTrip) "Stop Trip" else "Record Trip"
                )
            }
            SmallFloatingActionButton(
                onClick = {
                    val entries = MapStyle.entries
                    mapStyle = entries[(mapStyle.ordinal + 1) % entries.size]
                },
                containerColor = p.surface,
                contentColor = p.textPrimary
            ) {
                Icon(Icons.Default.Layers, contentDescription = "Map Style")
            }
            SmallFloatingActionButton(
                onClick = {
                    mapViewRef?.controller?.animateTo(GeoPoint(myLat, myLon))
                },
                containerColor = p.surface,
                contentColor = p.accent
            ) {
                Icon(Icons.Default.MyLocation, contentDescription = "Recenter")
            }
            SmallFloatingActionButton(
                onClick = { showOfflineMaps = true },
                containerColor = p.surface,
                contentColor = p.textPrimary
            ) {
                Icon(Icons.Default.SdStorage, contentDescription = "Offline Maps & MBTiles")
            }
            SmallFloatingActionButton(
                onClick = {
                    val map = mapViewRef ?: return@SmallFloatingActionButton
                    val cm = CacheManager(map)
                    val bb = map.boundingBox
                    downloadStatus = "Caching area..."
                    cm.downloadAreaAsyncNoUI(
                        context,
                        bb,
                        map.zoomLevelDouble.toInt().coerceIn(8, 15),
                        (map.zoomLevelDouble.toInt() + 2).coerceAtMost(16),
                        object : CacheManager.CacheManagerCallback {
                            override fun onTaskComplete() { downloadStatus = "Offline tiles saved" }
                            override fun updateProgress(p0: Int, p1: Int, p2: Int, p3: Int) {}
                            override fun downloadStarted() {}
                            override fun setPossibleTilesInArea(p0: Int) {}
                            override fun onTaskFailed(errors: Int) { downloadStatus = "Tile cache: $errors errors" }
                        }
                    )
                },
                containerColor = p.surface,
                contentColor = p.secondary
            ) {
                Icon(Icons.Default.CloudDownload, contentDescription = "Download Offline Map")
            }
        }

        // Bottom GPS & Compass HUD Card
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            downloadStatus?.let { msg ->
                Surface(shape = RoundedCornerShape(10.dp), color = p.surface) {
                    Text(
                        text = msg,
                        color = p.accent,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            if (isRecordingTrip || trips.isNotEmpty()) {
                val latest = trips.firstOrNull()
                WaymarkCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isRecordingTrip) "Recording Trip (${activeTripPoints.size} pts)" else (latest?.name ?: "Trips"),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isRecordingTrip) p.warning else p.accent,
                                maxLines = 1
                            )
                            if (!isRecordingTrip && latest != null) {
                                Text(
                                    text = "${formatDistance(latest.distanceMeters, prefs.useImperialUnits)} • Climb ${latest.climbMeters.toInt()}m",
                                    fontSize = 11.sp,
                                    color = p.textSecondary
                                )
                            }
                        }
                        if (!isRecordingTrip && latest != null) {
                            OutlinedButton(
                                onClick = {
                                    val gpx = repository.buildTripGpx(latest)
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/gpx+xml"
                                        putExtra(Intent.EXTRA_SUBJECT, "${latest.name}.gpx")
                                        putExtra(Intent.EXTRA_TEXT, gpx)
                                    }
                                    context.startActivity(Intent.createChooser(send, "Export GPX"))
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text("Export GPX", fontSize = 11.sp, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            if (showCompassHud && targetContact != null) {
                CompassHudCard(
                    myLat = myLat,
                    myLon = myLon,
                    target = targetContact,
                    useImperial = prefs.useImperialUnits
                )
            }

            WaymarkCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Grid ${MeshCoreProtocol.toMaidenhead(myLat, myLon)} • ${mapStyle.label}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = p.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "%.5f, %.5f".format(myLat, myLon),
                            fontSize = 12.sp,
                            color = p.textSecondary,
                            maxLines = 1
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Button(
                        onClick = { repository.syncPhoneGpsToRadio() },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = p.accent)
                    ) {
                        Text("Sync GPS", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }

    if (showOfflineMaps) {
        OfflineMapsSheet(
            onDismiss = { showOfflineMaps = false },
            onSelectMbtiles = { file ->
                try {
                    val provider = org.osmdroid.tileprovider.MapTileProviderBasic(context)
                    mapViewRef?.tileProvider = provider
                    downloadStatus = "Loaded ${file.name}"
                } catch (e: Exception) {
                    downloadStatus = "MBTiles error: ${e.message}"
                }
            }
        )
    }
}

@Composable
private fun CompassHudCard(
    myLat: Double,
    myLon: Double,
    target: Contact,
    useImperial: Boolean
) {
    val p = LocalWaymarkPalette.current
    val context = LocalContext.current
    var azimuthDeg by remember { mutableFloatStateOf(0f) }

    DisposableEffect(Unit) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val rotSensor = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val listener = object : SensorEventListener {
            private val rotMatrix = FloatArray(9)
            private val orientation = FloatArray(3)
            override fun onSensorChanged(event: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                SensorManager.getOrientation(rotMatrix, orientation)
                val deg = Math.toDegrees(orientation[0].toDouble()).toFloat()
                azimuthDeg = (deg + 360f) % 360f
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        if (rotSensor != null) {
            sm.registerListener(listener, rotSensor, SensorManager.SENSOR_DELAY_UI)
        }
        onDispose {
            sm?.unregisterListener(listener)
        }
    }

    val distMeters = MeshCoreProtocol.distanceMeters(myLat, myLon, target.latitude, target.longitude)
    val bearing = MeshCoreProtocol.bearingDegrees(myLat, myLon, target.latitude, target.longitude).toFloat()
    val relativeAngle = (bearing - azimuthDeg + 360f) % 360f

    WaymarkCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Canvas(modifier = Modifier.size(64.dp)) {
                val r = size.minDimension / 2f
                drawCircle(color = p.border, radius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(3f))
                rotate(degrees = relativeAngle, pivot = center) {
                    drawLine(
                        color = p.accent,
                        start = center,
                        end = Offset(center.x, center.y - r * 0.8f),
                        strokeWidth = 6f
                    )
                    drawCircle(color = p.accent, radius = 6f, center = Offset(center.x, center.y - r * 0.8f))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Compass HUD → ${target.name}", fontWeight = FontWeight.Bold, color = p.accent, fontSize = 14.sp)
                Text(
                    "Distance: ${formatDistance(distMeters, useImperial)}  •  Bearing: ${bearing.toInt()}°",
                    color = p.textPrimary,
                    fontSize = 13.sp
                )
                Text(
                    "Phone Heading: ${azimuthDeg.toInt()}°",
                    color = p.textSecondary,
                    fontSize = 11.sp
                )
            }
        }
    }
}
