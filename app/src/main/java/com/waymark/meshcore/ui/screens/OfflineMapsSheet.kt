package com.waymark.meshcore.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.waymark.meshcore.ui.components.WaymarkCard
import com.waymark.meshcore.ui.theme.LocalWaymarkPalette
import org.osmdroid.config.Configuration
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineMapsSheet(
    onDismiss: () -> Unit,
    onSelectMbtiles: (File) -> Unit
) {
    val p = LocalWaymarkPalette.current
    val context = LocalContext.current
    val mapsDir = remember {
        File(context.filesDir, "offline_maps").apply { mkdirs() }
    }
    val cacheDir = remember { Configuration.getInstance().osmdroidTileCache }

    fun dirSizeMb(dir: File?): Double {
        if (dir == null || !dir.exists()) return 0.0
        val bytes = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        return bytes / (1024.0 * 1024.0)
    }

    var cacheMb by remember { mutableDoubleStateOf(dirSizeMb(cacheDir)) }
    var mbtilesFiles by remember {
        mutableStateOf(mapsDir.listFiles()?.filter { it.extension.equals("mbtiles", true) }.orEmpty())
    }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try {
                val name = "offline_${System.currentTimeMillis()}.mbtiles"
                val dest = File(mapsDir, name)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                }
                mbtilesFiles = mapsDir.listFiles()?.filter { it.extension.equals("mbtiles", true) }.orEmpty()
                statusMsg = "Imported ${dest.name}"
            } catch (e: Exception) {
                statusMsg = "Import failed: ${e.message}"
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = p.bg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Offline Maps & Cache", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)

            WaymarkCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Cached Map Tiles", fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 14.sp)
                        Text("%.2f MB on disk".format(cacheMb), fontSize = 12.sp, color = p.textSecondary)
                    }
                    OutlinedButton(onClick = {
                        cacheDir?.deleteRecursively()
                        cacheDir?.mkdirs()
                        cacheMb = dirSizeMb(cacheDir)
                        statusMsg = "Tile cache cleared"
                    }) {
                        Text("Clear Cache", color = p.danger, fontSize = 12.sp)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Imported .mbtiles Packs", fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 14.sp)
                Button(
                    onClick = { picker.launch(arrayOf("*/*")) },
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent)
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import .mbtiles", fontSize = 12.sp)
                }
            }

            statusMsg?.let {
                Text(it, fontSize = 12.sp, color = p.accent)
            }

            if (mbtilesFiles.isEmpty()) {
                Text(
                    "No .mbtiles files imported yet. Use \"Import .mbtiles\" to load offline raster tile packs from device storage.",
                    fontSize = 12.sp,
                    color = p.textSecondary
                )
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 200.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(mbtilesFiles, key = { it.absolutePath }) { f ->
                        WaymarkCard(
                            onClick = {
                                onSelectMbtiles(f)
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(f.name, fontWeight = FontWeight.SemiBold, color = p.textPrimary, fontSize = 13.sp)
                                    Text("%.2f MB".format(f.length() / (1024.0 * 1024.0)), fontSize = 11.sp, color = p.textSecondary)
                                }
                                IconButton(onClick = {
                                    f.delete()
                                    mbtilesFiles = mapsDir.listFiles()?.filter { it.extension.equals("mbtiles", true) }.orEmpty()
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = p.danger)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
