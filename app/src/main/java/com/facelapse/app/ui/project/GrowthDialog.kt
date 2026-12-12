package com.facelapse.app.ui.project

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.facelapse.app.domain.Interval
import com.facelapse.app.domain.model.Photo
import java.time.format.DateTimeFormatter

@Composable
fun GrowthDialog(all: List<Photo>, close: () -> Unit, applyCut: (Interval, String?) -> Unit) {
    val portraits = remember(all) { all.filter { it.isProcessed && it.needsChoice != true }.sortedBy { it.timestamp } }
    var interval by remember { mutableStateOf(com.facelapse.app.domain.autoInterval(portraits)) }
    var reference by remember { mutableStateOf<String?>(null) }
    val date = remember { DateTimeFormatter.ofPattern("d MMM yy") }
    AlertDialog(onDismissRequest = close, title = { Text("Watch them grow") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${portraits.size} aligned portraits · ${all.size - portraits.size} skipped")
                Text("Pick one portrait per period, favouring detail and centred faces. Confirm faces in group shots to include them.")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Interval.values().forEach { option ->
                        FilterChip(interval == option, { interval = option }, { Text(option.label) })
                    }
                }
                Text("Match a setting", style = MaterialTheme.typography.titleMedium)
                Text("Optional. Tap a favourite to keep it and favour similar background colours. Tap again to clear.")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(portraits, key = { it.id }) { photo ->
                        val selected = photo.id == reference
                        Surface(shape = MaterialTheme.shapes.medium,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant) {
                            Column(Modifier.selectable(selected) { reference = if (selected) null else photo.id }.padding(4.dp)) {
                                AsyncImage(photo.originalUri, null, Modifier.size(94.dp), contentScale = ContentScale.Crop)
                                Text(if (selected) "Selected" else photo.timestamp.format(date),
                                    Modifier.padding(4.dp), style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
                Text("Your edit is saved automatically. Creating a new edit replaces the previous selection. All originals stay in the project.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { Button({ applyCut(interval, reference) }, enabled = portraits.size >= 2) { Text("Create edit") } },
        dismissButton = { TextButton(close) { Text("Cancel") } })
}
