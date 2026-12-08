package com.island.dynamic.ui.hub.tools

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.MainActivity
import com.island.dynamic.domain.model.ConversionStatus
import com.island.dynamic.domain.model.HubOverlayAction
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.tools.converter.ConversionCategory
import com.island.dynamic.tools.converter.ConversionFormat
import com.island.dynamic.tools.hub.ToolHubManager
import com.island.dynamic.ui.hub.CrestActionHeader
import com.island.dynamic.ui.hub.CrestCard
import com.island.dynamic.ui.hub.CrestChip
import com.island.dynamic.ui.hub.CrestInputField
import com.island.dynamic.ui.hub.CrestIosSwitch
import com.island.dynamic.ui.hub.CrestPrimaryButton
import com.island.dynamic.ui.hub.CrestTokens
import com.island.dynamic.ui.hub.formatByteCount
import com.island.dynamic.ui.hub.launchOverlayHubAction
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilesConverterTab(
    hub: ToolHubManager,
    outputFolderUri: String,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val convState by hub.conversionManager.state.collectAsState()
    var subTab by remember { mutableIntStateOf(0) } // 0=Convert, 1=Tidy/Edit, 2=Actions
    var pageRangeInput by remember { mutableStateOf("1-2") }
    var passwordInput by remember { mutableStateOf("") }
    var rotateDeg by remember { mutableIntStateOf(90) }
    var selectedTaskId by remember { mutableStateOf<String?>(null) }

    val hasRegistry = LocalActivityResultRegistryOwner.current != null
    val filePicker = if (hasRegistry) {
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) {
                hub.conversionManager.addUris(uris)
            }
        }
    } else null

    val folderPicker = if (hasRegistry) {
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    )
                }
                scope.launch {
                    hub.settingsRepository.update { it.copy(converterOutputFolderUri = uri.toString()) }
                }
            }
        }
    } else null

    val shelfItems by hub.shelfManager.itemsFlow.collectAsState(initial = emptyList())
    val importFromShelf = {
        val uris = shelfItems.mapNotNull { it.filePath?.let { p ->
            val f = File(p)
            if (f.exists()) runCatching { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f) }.getOrNull() else null
        } }
        if (uris.isNotEmpty()) hub.conversionManager.addUris(uris)
    }

    val activeTask = convState.tasks.firstOrNull { it.id == selectedTaskId } ?: convState.tasks.firstOrNull()
    val activeInputFmt = activeTask?.let { ConversionFormat.fromId(it.inputFormatId) }
    val validTargets = remember(activeInputFmt) { ConversionFormat.validTargetFormats(activeInputFmt) }
    val allDistinctOutputFormats = remember {
        ConversionFormat.entries.filter { it != ConversionFormat.HEIC }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader(
            title = "Files",
            subtitle = if (outputFolderUri.isBlank()) "Save: Documents/DynamicIslandConverted" else "Save: Custom SAF Folder",
            isPinned = isPinned,
            onRefresh = { hub.conversionManager.clearFinished() },
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse
        )

        // Add files row: Pick / Shelf / Paste / Output Folder
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CrestChip(
                label = "Pick Files",
                selected = true,
                leadingIcon = Icons.Rounded.Add,
                onClick = {
                    if (filePicker != null) {
                        filePicker.launch(arrayOf("*/*"))
                    } else {
                        launchOverlayHubAction(context, HubToolId.FILES_CONVERTER, HubOverlayAction.PICK_CONVERT_FILES, onCollapse)
                    }
                }
            )
            if (shelfItems.isNotEmpty()) {
                CrestChip(
                    label = "From Shelf (${shelfItems.size})",
                    selected = false,
                    onClick = importFromShelf
                )
            }
            CrestChip(
                label = "Paste",
                selected = false,
                leadingIcon = Icons.Rounded.ContentPaste,
                onClick = { hub.conversionManager.addFromClipboard() }
            )
            CrestChip(
                label = if (outputFolderUri.isBlank()) "Folder" else "Custom",
                selected = outputFolderUri.isNotBlank(),
                leadingIcon = Icons.Rounded.Folder,
                onClick = {
                    if (folderPicker != null) folderPicker.launch(null)
                    else launchOverlayHubAction(context, HubToolId.FILES_CONVERTER, HubOverlayAction.PICK_CONVERTER_FOLDER, onCollapse)
                }
            )
        }

        // Recent files quick re-add
        if (convState.recentFiles.isNotEmpty() && convState.tasks.isEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Recently picked", color = CrestTokens.TextSecondary, fontSize = 11.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    convState.recentFiles.take(6).forEach { rec ->
                        CrestChip(
                            label = rec.fileName.take(18),
                            selected = false,
                            onClick = { hub.conversionManager.addUris(listOf(Uri.parse(rec.sourceUri))) }
                        )
                    }
                }
            }
        }

        // Queued / Active Files List
        if (convState.tasks.isEmpty()) {
            CrestCard {
                Text(
                    "Drop / Share files with \"Convert with Island\" or tap Pick Files above.",
                    color = CrestTokens.TextPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Supports TXT ↔ PDF/DOCX/MD/HTML/RTF/ODT/EPUB (with Bangla Unicode), Images PNG/JPG/WEBP/BMP/GIF + OCR, Audio WAV/MP3/M4A/AAC, Video MP4/WEBM/GIF.",
                    color = CrestTokens.TextSecondary,
                    fontSize = 11.sp
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                convState.tasks.forEach { task ->
                    val isSel = activeTask?.id == task.id
                    CrestCard(
                        borderColor = if (isSel) Color.White.copy(alpha = 0.7f) else CrestTokens.BorderDark,
                        padding = PaddingValues(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedTaskId = task.id }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    task.fileName,
                                    color = CrestTokens.TextPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    buildString {
                                        append(formatByteCount(task.fileSizeBytes))
                                        append(" • ")
                                        append(task.inputFormatId.uppercase())
                                        if (task.targetFormatId != null) {
                                            append(" → ")
                                            append(task.targetFormatId.uppercase())
                                        }
                                    },
                                    color = CrestTokens.TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                            when (task.status) {
                                ConversionStatus.WAITING -> Text("Waiting", color = CrestTokens.TextSecondary, fontSize = 11.sp)
                                ConversionStatus.WORKING -> Text("Working…", color = CrestTokens.AccentBlue, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                ConversionStatus.DONE -> Icon(Icons.Rounded.CheckCircle, null, tint = CrestTokens.ToggleGreen, modifier = Modifier.size(16.dp))
                                ConversionStatus.ERROR -> Icon(Icons.Rounded.ErrorOutline, null, tint = CrestTokens.AccentRed, modifier = Modifier.size(16.dp))
                                ConversionStatus.CANCELLED -> Text("Stopped", color = CrestTokens.AccentAmber, fontSize = 11.sp)
                            }
                            IconButton(
                                onClick = { hub.conversionManager.removeTask(task.id) },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(Icons.Rounded.Close, "Remove", tint = CrestTokens.TextMuted, modifier = Modifier.size(14.dp))
                            }
                        }

                        if (task.status == ConversionStatus.WORKING) {
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { task.progress.coerceIn(0.1f, 0.99f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = CrestTokens.ToggleGreen,
                                trackColor = CrestTokens.CardElevated
                            )
                        }
                        if (!task.errorMessage.isNullOrBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(task.errorMessage, color = CrestTokens.AccentRed, fontSize = 11.sp)
                        }
                        if (task.status == ConversionStatus.DONE && task.outputUri != null) {
                            Spacer(Modifier.height(6.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    task.outputDisplayPath ?: "Saved",
                                    color = CrestTokens.ToggleGreen,
                                    fontSize = 10.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                CrestChip(
                                    label = "Open",
                                    selected = false,
                                    leadingIcon = Icons.Rounded.OpenInNew,
                                    onClick = { hub.conversionManager.openOutput(task.outputUri) }
                                )
                                CrestChip(
                                    label = "Share",
                                    selected = false,
                                    leadingIcon = Icons.Rounded.Share,
                                    onClick = { hub.conversionManager.shareOutput(task.outputUri, task.fileName) }
                                )
                                CrestChip(
                                    label = "+ Shelf",
                                    selected = false,
                                    onClick = { hub.shelfManager.addUris(listOf(Uri.parse(task.outputUri))) }
                                )
                            }
                            if (convState.tasks.any { it.status == ConversionStatus.DONE }) {
                                Spacer(Modifier.height(6.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    CrestPrimaryButton("Done", onClick = { hub.conversionManager.clearFinished() })
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3 Sub-tabs: Convert | Tidy/Edit | Actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(CrestTokens.CardDark)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf("Convert", "Tidy/Edit", "Actions").forEachIndexed { idx, label ->
                val active = subTab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (active) CrestTokens.ActivePillBg else Color.Transparent)
                        .clickable { subTab = idx }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        color = if (active) CrestTokens.ActivePillFg else CrestTokens.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                    )
                }
            }
        }

        if (!convState.actionStatusMessage.isNullOrBlank()) {
            CrestCard(containerColor = Color(0xFF102016), borderColor = CrestTokens.ToggleGreen.copy(alpha = 0.45f)) {
                Text(convState.actionStatusMessage!!, color = CrestTokens.TextPrimary, fontSize = 11.5.sp)
            }
        }

        when (subTab) {
            0 -> {
                // Convert Sub-tab
                CrestCard {
                    Text(
                        "Output format" + (activeTask?.let { " for ${it.fileName}" } ?: ""),
                        color = CrestTokens.TextSecondary,
                        fontSize = 11.5.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        allDistinctOutputFormats.forEach { fmt ->
                            val isValid = activeTask == null || fmt in validTargets
                            val isChosen = activeTask?.targetFormatId == fmt.id
                            CrestChip(
                                label = fmt.label,
                                selected = isChosen,
                                enabled = isValid && activeTask != null,
                                onClick = {
                                    activeTask?.let { t ->
                                        hub.conversionManager.setTaskTargetFormat(t.id, fmt.id)
                                        if (convState.tasks.size > 1) {
                                            hub.conversionManager.setTargetFormatForAllWaiting(fmt.id)
                                        }
                                    }
                                }
                            )
                        }
                    }

                    // Context-aware quality / bitrate / OCR options
                    val cat = activeInputFmt?.category
                    if (cat == ConversionCategory.IMAGE || cat == ConversionCategory.DOCUMENT || cat == null) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Quality: ${convState.options.imageQuality}%", color = CrestTokens.TextSecondary, fontSize = 11.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf(0 to "Orig", 1080 to "1080w", 720 to "720w").forEach { (w, lbl) ->
                                    CrestChip(
                                        label = lbl,
                                        selected = convState.options.imageMaxWidthPx == w,
                                        onClick = { hub.conversionManager.updateOptions { it.copy(imageMaxWidthPx = w) } }
                                    )
                                }
                            }
                        }
                        Slider(
                            value = convState.options.imageQuality.toFloat(),
                            onValueChange = { v -> hub.conversionManager.updateOptions { it.copy(imageQuality = v.toInt()) } },
                            valueRange = 20f..100f,
                            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("OCR scanned PDF/Image (Latin)", color = CrestTokens.TextSecondary, fontSize = 11.sp)
                            CrestIosSwitch(
                                checked = convState.options.enableOcrOnPdfAndImages,
                                onCheckedChange = { on -> hub.conversionManager.updateOptions { it.copy(enableOcrOnPdfAndImages = on) } }
                            )
                        }
                    }
                    if (cat == ConversionCategory.AUDIO || cat == ConversionCategory.VIDEO) {
                        Spacer(Modifier.height(8.dp))
                        Text("Audio bitrate / Video height", color = CrestTokens.TextSecondary, fontSize = 11.sp)
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(128, 192, 320).forEach { kbps ->
                                CrestChip(
                                    label = "${kbps}k",
                                    selected = convState.options.audioBitrateKbps == kbps,
                                    onClick = { hub.conversionManager.updateOptions { it.copy(audioBitrateKbps = kbps) } }
                                )
                            }
                            if (cat == ConversionCategory.VIDEO) {
                                listOf(0 to "Orig", 720 to "720p", 480 to "480p").forEach { (h, lbl) ->
                                    CrestChip(
                                        label = lbl,
                                        selected = convState.options.videoTargetHeightPx == h,
                                        onClick = { hub.conversionManager.updateOptions { it.copy(videoTargetHeightPx = h) } }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    val anyReady = convState.tasks.any { it.targetFormatId != null }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        CrestPrimaryButton(
                            text = if (convState.isBatchRunning) "Converting…" else "Start",
                            enabled = anyReady && !convState.isBatchRunning,
                            onClick = { hub.conversionManager.startBatchConversion() },
                            modifier = Modifier.weight(1f)
                        )
                        if (convState.isBatchRunning) {
                            CrestPrimaryButton(
                                text = "Cancel",
                                containerColor = CrestTokens.AccentRed,
                                contentColor = Color.White,
                                onClick = { hub.conversionManager.cancelBatch() }
                            )
                        }
                    }
                }
            }

            1 -> {
                // Tidy/Edit Sub-tab
                CrestCard {
                    Text("PDF & Document Tidy Tools", color = CrestTokens.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CrestChip("Merge PDFs", false, onClick = {
                            hub.conversionManager.runTidyAction("Merge PDFs") { hub.conversionManager.mergeSelectedPdfs() }
                        })
                        CrestChip("Images → PDF", false, onClick = {
                            hub.conversionManager.runTidyAction("Images to PDF") { hub.conversionManager.mergeSelectedImagesToPdf() }
                        })
                        CrestChip("Rotate ${rotateDeg}°", false, onClick = {
                            rotateDeg = (rotateDeg + 90) % 360
                            hub.conversionManager.runTidyAction("Rotate PDF") {
                                hub.conversionManager.rotateOrCompressOrStripOrLockPdf("rotate", rotateDeg = 90)
                            }
                        })
                        CrestChip("Compress PDF", false, onClick = {
                            hub.conversionManager.runTidyAction("Compress PDF") {
                                hub.conversionManager.rotateOrCompressOrStripOrLockPdf("compress", qualityPct = convState.options.imageQuality)
                            }
                        })
                        CrestChip("Extract Images", false, onClick = {
                            hub.conversionManager.runTidyAction("Extract Images") {
                                hub.conversionManager.rotateOrCompressOrStripOrLockPdf("extract_images")
                            }
                        })
                        CrestChip("Strip Metadata", false, onClick = {
                            hub.conversionManager.runTidyAction("Strip Metadata") {
                                hub.conversionManager.rotateOrCompressOrStripOrLockPdf("strip")
                            }
                        })
                        CrestChip("OCR Searchable PDF", false, onClick = {
                            hub.conversionManager.runTidyAction("OCR Searchable PDF") {
                                hub.conversionManager.rotateOrCompressOrStripOrLockPdf("searchable_ocr")
                            }
                        })
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        CrestInputField(
                            value = pageRangeInput,
                            onValueChange = { pageRangeInput = it },
                            placeholder = "Pages e.g. 1-3,5",
                            modifier = Modifier.weight(1f)
                        )
                        CrestChip("Split", false, onClick = {
                            hub.conversionManager.runTidyAction("Split PDF") {
                                hub.conversionManager.splitFirstPdf(pageRangeInput)
                            }
                        })
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        CrestInputField(
                            value = passwordInput,
                            onValueChange = { passwordInput = it },
                            placeholder = "PDF / ZIP password",
                            modifier = Modifier.weight(1f)
                        )
                        CrestChip("Lock", false, onClick = {
                            hub.conversionManager.runTidyAction("Protect PDF") {
                                hub.conversionManager.rotateOrCompressOrStripOrLockPdf("lock", password = passwordInput)
                            }
                        })
                        CrestChip("Unlock", false, onClick = {
                            hub.conversionManager.runTidyAction("Unlock PDF") {
                                hub.conversionManager.rotateOrCompressOrStripOrLockPdf("unlock", password = passwordInput)
                            }
                        })
                    }
                }
            }

            else -> {
                // Actions Sub-tab
                CrestCard {
                    Text("Archive, Hash, Diff & EXIF Actions", color = CrestTokens.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    CrestInputField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        placeholder = "Optional ZIP password (blank = plain ZIP)"
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CrestChip("ZIP Files", false, onClick = {
                            hub.conversionManager.runTidyAction("ZIP") {
                                hub.conversionManager.zipAllTasks(passwordInput.ifBlank { null })
                            }
                        })
                        CrestChip("Unzip", false, onClick = {
                            hub.conversionManager.runTidyAction("Unzip") {
                                val msg = hub.conversionManager.unzipFirstTask(passwordInput.ifBlank { null })
                                Uri.EMPTY to msg
                            }
                        })
                        CrestChip("Checksums", false, onClick = {
                            hub.conversionManager.computeChecksumFirstTask()
                        })
                        CrestChip("Compare 2 Files", false, onClick = {
                            hub.conversionManager.compareFirstTwoTasks()
                        })
                        CrestChip("Copy as Table", false, onClick = {
                            hub.conversionManager.copyFirstTaskAsTable()
                        })
                        CrestChip("Read Photo Dates", false, onClick = {
                            hub.conversionManager.readPhotoDatesAndRename(batchCreateCopies = false)
                        })
                        CrestChip("Rename w/ Date", false, onClick = {
                            hub.conversionManager.readPhotoDatesAndRename(batchCreateCopies = true)
                        })
                    }

                    convState.checksumResult?.let { cs ->
                        Spacer(Modifier.height(8.dp))
                        CrestCard(containerColor = CrestTokens.CardElevated) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("SHA-256", color = CrestTokens.TextSecondary, fontSize = 11.sp)
                                Icon(
                                    Icons.Rounded.ContentCopy,
                                    "Copy",
                                    tint = CrestTokens.TextPrimary,
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clickable {
                                            hub.copyPlainText("SHA-256", "MD5: ${cs.md5}\nSHA-1: ${cs.sha1}\nSHA-256: ${cs.sha256}")
                                        }
                                )
                            }
                            Text(cs.sha256, color = CrestTokens.TextPrimary, fontSize = 10.sp)
                            Text("MD5: ${cs.md5}", color = CrestTokens.TextSecondary, fontSize = 10.sp)
                        }
                    }

                    convState.diffResult?.let { diff ->
                        Spacer(Modifier.height(8.dp))
                        CrestCard(containerColor = CrestTokens.CardElevated) {
                            Text(
                                if (diff.identical) "Files are identical" else "+${diff.addedLines} / -${diff.removedLines} lines differ",
                                color = if (diff.identical) CrestTokens.ToggleGreen else CrestTokens.AccentAmber,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            diff.previewLines.take(5).forEach { line ->
                                Text(line, color = CrestTokens.TextSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    if (convState.photoDates.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        convState.photoDates.forEach { pd ->
                            Text(
                                "${pd.fileName}: ${pd.exifDateTime ?: "No EXIF"} → ${pd.suggestedPrefix}",
                                color = CrestTokens.TextSecondary,
                                fontSize = 10.5.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
