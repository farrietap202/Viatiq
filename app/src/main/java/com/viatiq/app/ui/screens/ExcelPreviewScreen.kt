package com.viatiq.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.viatiq.app.excel.ExcelExporter
import com.viatiq.app.model.DateFormats
import com.viatiq.app.model.ExcelReportData
import com.viatiq.app.model.InvoiceRecord
import com.viatiq.app.ui.components.InvoiceThumbnail
import com.viatiq.app.ui.components.accentColor
import com.viatiq.app.ui.theme.ViatiqNavy
import com.viatiq.app.ui.theme.ViatiqTeal
import kotlinx.coroutines.launch

@Composable
fun ExcelPreviewScreen(
    report: ExcelReportData,
    fileName: String,
    currencySymbol: String,
    useCommaDecimal: Boolean,
    isArchivedView: Boolean,
    onFileNameChange: (String) -> Unit,
    onExcelDownloaded: (displayPath: String, fileName: String) -> Unit,
    onAddCameraToBatch: () -> Unit,
    onAddGalleryToBatch: () -> Unit,
    onAddManualToBatch: () -> Unit,
    onEditInvoice: (InvoiceRecord) -> Unit,
    onDeleteInvoice: (InvoiceRecord) -> Unit,
    onPreviewImage: (String) -> Unit,
    onBack: () -> Unit,
    onClearAll: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 0 = Reporte Viáticos, 1 = Detalle Facturas, 2 = Fotos facturas
    var selectedTab by remember { mutableIntStateOf(0) }
    var isExporting by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var pendingDeleteInvoice by remember { mutableStateOf<InvoiceRecord?>(null) }

    val gridLineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
    val zebraBg = MaterialTheme.colorScheme.surfaceContainerLow

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isArchivedView) "Reporte en Creados" else "Vista previa Excel",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${report.summaryRows.size} fila${if (report.summaryRows.size == 1) "" else "s"} • ${report.detailRecords.size} factura${if (report.detailRecords.size == 1) "" else "s"} • 3 hojas con fotos",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!isArchivedView) {
                IconButton(onClick = { showClearConfirm = true }) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = "Limpiar lista",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Scrollable Body
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Archived report edit controls (add MORE invoices right into this Excel!)
            if (isArchivedView) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.FolderCopy,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Puedes agregar, editar o eliminar facturas de este Excel y volver a descargarlo actualizado.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = onAddCameraToBatch,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Cámara", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }
                            FilledTonalButton(
                                onClick = onAddGalleryToBatch,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Galería", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }
                            FilledTonalButton(
                                onClick = onAddManualToBatch,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Rounded.EditNote, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Manual", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }
                        }
                    }
                }
            }

            // File name input
            OutlinedTextField(
                value = fileName,
                onValueChange = onFileNameChange,
                enabled = !isArchivedView,
                label = { Text("Nombre del archivo Excel") },
                suffix = { Text(".xlsx", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )

            // 3-Sheet Preview Selector
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    label = { Text("1. Reporte Viáticos") }
                )
                FilterChip(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    label = { Text("2. Detalle (${report.detailRecords.size})") }
                )
                FilterChip(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    label = { Text("3. Fotos facturas (${report.detailRecords.count { it.imagePath.isNotBlank() }})") }
                )
            }

            when (selectedTab) {
                0 -> {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            SummaryExcelTable(
                                report = report,
                                useCommaDecimal = useCommaDecimal,
                                gridLineColor = gridLineColor,
                                zebraBg = zebraBg
                            )
                        }
                    }
                }

                1 -> {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            DetailExcelTable(
                                report = report,
                                useCommaDecimal = useCommaDecimal,
                                gridLineColor = gridLineColor,
                                zebraBg = zebraBg,
                                onPreviewImage = onPreviewImage
                            )
                        }
                    }
                }

                else -> {
                    // Sheet 3 Preview: Fotos facturas (tap to zoom, edit, or delete!)
                    if (report.detailRecords.isEmpty()) {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Este reporte no tiene facturas aún. Usa Cámara, Galería o Manual para agregar.",
                                modifier = Modifier.padding(24.dp),
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            report.detailRecords.forEachIndexed { idx, rec ->
                                PhotoSheetPreviewCard(
                                    index = idx + 1,
                                    record = rec,
                                    currencySymbol = currencySymbol,
                                    useCommaDecimal = useCommaDecimal,
                                    onPhotoClick = {
                                        if (rec.imagePath.isNotBlank()) onPreviewImage(rec.imagePath)
                                        else onEditInvoice(rec)
                                    },
                                    onEditClick = { onEditInvoice(rec) },
                                    onDeleteClick = { pendingDeleteInvoice = rec }
                                )
                            }
                        }
                    }
                }
            }

            // Info Hint
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isArchivedView) {
                            "El Excel (.xlsx) incluye las 3 hojas: Reporte Viáticos, Detalle Facturas y Fotos facturas con todas las imágenes reales incrustadas."
                        } else {
                            "El Excel (.xlsx) incluye 3 hojas: Reporte Viáticos, Detalle Facturas y Fotos facturas con las imágenes reales. Al descargarlo, se guarda automáticamente en \"Creados\" y el inicio queda listo para un nuevo proceso."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
        }

        // Bottom Export Action Bar (Descargar / Compartir / Abrir Excel)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 12.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            if (isExporting || report.detailRecords.isEmpty()) return@Button
                            isExporting = true
                            scope.launch {
                                val sanitized = ExcelExporter.sanitizeFileName(fileName)
                                val res = ExcelExporter.saveToDownloads(context, report, fileName)
                                isExporting = false
                                res.onSuccess { (displayPath, _) ->
                                    onExcelDownloaded(displayPath, sanitized)
                                }.onFailure { err ->
                                    onShowMessage("Error al guardar Excel: ${err.message ?: "intenta de nuevo"}")
                                }
                            }
                        },
                        enabled = report.detailRecords.isNotEmpty(),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ViatiqTeal,
                            contentColor = Color.White
                        )
                    ) {
                        if (isExporting) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                        } else {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(19.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isArchivedView) "Descargar" else "Descargar Excel",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    FilledTonalButton(
                        onClick = {
                            if (isExporting || report.detailRecords.isEmpty()) return@FilledTonalButton
                            isExporting = true
                            scope.launch {
                                val res = ExcelExporter.shareXlsx(context, report, fileName)
                                isExporting = false
                                res.onFailure { err ->
                                    onShowMessage("No se pudo compartir: ${err.message}")
                                }
                            }
                        },
                        enabled = report.detailRecords.isNotEmpty(),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Compartir", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }

                OutlinedButton(
                    onClick = {
                        if (isExporting || report.detailRecords.isEmpty()) return@OutlinedButton
                        isExporting = true
                        scope.launch {
                            val res = ExcelExporter.openInExternalApp(context, report, fileName)
                            isExporting = false
                            res.onFailure { err ->
                                onShowMessage(err.message ?: "No hay visor de Excel instalado")
                            }
                        }
                    },
                    enabled = report.detailRecords.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Abrir en Excel / Sheets", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    pendingDeleteInvoice?.let { rec ->
        AlertDialog(
            onDismissRequest = { pendingDeleteInvoice = null },
            title = { Text("¿Eliminar esta factura?", fontWeight = FontWeight.Bold) },
            text = {
                Text("Se eliminará ${rec.category.label} del ${DateFormats.toDisplayDate(rec.date)} (${DateFormats.formatAmountReadable(rec.amount, useCommaDecimal)}) de este reporte y se recalcularán los totales automáticamente.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteInvoice = null
                        onDeleteInvoice(rec)
                    }
                ) {
                    Text("Eliminar", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteInvoice = null }) { Text("Cancelar") }
            }
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("¿Limpiar sin guardar?", fontWeight = FontWeight.Bold) },
            text = {
                Text("Esta acción borrará la lista actual sin guardarla en \"Creados\". Si quieres conservarla, mejor descarga el Excel.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearAll()
                    }
                ) {
                    Text("Sí, limpiar", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun PhotoSheetPreviewCard(
    index: Int,
    record: InvoiceRecord,
    currencySymbol: String,
    useCommaDecimal: Boolean,
    onPhotoClick: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onEditClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            InvoiceThumbnail(
                imagePath = record.imagePath,
                category = record.category,
                modifier = Modifier.size(64.dp),
                onClick = onPhotoClick
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "#$index",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(record.category.accentColor().copy(alpha = 0.16f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = record.category.label,
                            color = record.category.accentColor(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = DateFormats.toExcelShortDate(record.date),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = record.requestCode,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (record.imagePath.isNotBlank()) "Foto incluida en hoja 3 • Toca foto p/ zoom" else "Sin foto adjunta",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = DateFormats.formatAmountWithSymbol(record.amount, currencySymbol, useCommaDecimal),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = onDeleteClick, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Eliminar factura",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryExcelTable(
    report: ExcelReportData,
    useCommaDecimal: Boolean,
    gridLineColor: Color,
    zebraBg: Color
) {
    val wCuenta = 104.dp
    val wRequest = 200.dp
    val wFecha = 86.dp
    val wCat = 106.dp

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, gridLineColor, RoundedCornerShape(8.dp))
    ) {
        Row(modifier = Modifier.background(ViatiqNavy)) {
            ExcelCell("Cuenta", wCuenta, gridLineColor, Color.White, FontWeight.Bold, TextAlign.Start)
            ExcelCell("Request", wRequest, gridLineColor, Color.White, FontWeight.Bold, TextAlign.Start)
            ExcelCell("fecha", wFecha, gridLineColor, Color.White, FontWeight.Bold, TextAlign.End)
            ExcelCell("Desayuno", wCat, gridLineColor, Color.White, FontWeight.Bold, TextAlign.End)
            ExcelCell("Almuerzo", wCat, gridLineColor, Color.White, FontWeight.Bold, TextAlign.End)
            ExcelCell("Cena", wCat, gridLineColor, Color.White, FontWeight.Bold, TextAlign.End)
            ExcelCell("Parqueo", wCat, gridLineColor, Color.White, FontWeight.Bold, TextAlign.End)
            ExcelCell("Estadía", wCat, gridLineColor, Color.White, FontWeight.Bold, TextAlign.End)
        }

        report.summaryRows.forEachIndexed { idx, row ->
            val bg = if (idx % 2 == 1) zebraBg else Color.Transparent
            Row(modifier = Modifier.background(bg)) {
                ExcelCell(row.account, wCuenta, gridLineColor, MaterialTheme.colorScheme.onSurface, FontWeight.Normal, TextAlign.Start)
                ExcelCell(row.requestCode, wRequest, gridLineColor, MaterialTheme.colorScheme.onSurface, FontWeight.Normal, TextAlign.Start)
                ExcelCell(DateFormats.toExcelShortDate(row.date), wFecha, gridLineColor, MaterialTheme.colorScheme.onSurface, FontWeight.Normal, TextAlign.End)
                ExcelCell(formatOptional(row.desayuno, useCommaDecimal), wCat, gridLineColor, MaterialTheme.colorScheme.onSurface, FontWeight.Normal, TextAlign.End)
                ExcelCell(formatOptional(row.almuerzo, useCommaDecimal), wCat, gridLineColor, MaterialTheme.colorScheme.onSurface, FontWeight.Normal, TextAlign.End)
                ExcelCell(formatOptional(row.cena, useCommaDecimal), wCat, gridLineColor, MaterialTheme.colorScheme.onSurface, FontWeight.Normal, TextAlign.End)
                ExcelCell(formatOptional(row.parqueo, useCommaDecimal), wCat, gridLineColor, MaterialTheme.colorScheme.onSurface, FontWeight.Normal, TextAlign.End)
                ExcelCell(formatOptional(row.estadia, useCommaDecimal), wCat, gridLineColor, MaterialTheme.colorScheme.onSurface, FontWeight.Normal, TextAlign.End)
            }
        }

        Row(modifier = Modifier.background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f))) {
            ExcelCell("", wCuenta, gridLineColor, MaterialTheme.colorScheme.onSecondaryContainer, FontWeight.Bold, TextAlign.End)
            ExcelCell("", wRequest, gridLineColor, MaterialTheme.colorScheme.onSecondaryContainer, FontWeight.Bold, TextAlign.End)
            ExcelCell("Totales", wFecha, gridLineColor, MaterialTheme.colorScheme.onSecondaryContainer, FontWeight.Bold, TextAlign.End)
            ExcelCell(DateFormats.formatAmountReadable(report.totalDesayuno, useCommaDecimal), wCat, gridLineColor, MaterialTheme.colorScheme.onSecondaryContainer, FontWeight.Bold, TextAlign.End)
            ExcelCell(DateFormats.formatAmountReadable(report.totalAlmuerzo, useCommaDecimal), wCat, gridLineColor, MaterialTheme.colorScheme.onSecondaryContainer, FontWeight.Bold, TextAlign.End)
            ExcelCell(DateFormats.formatAmountReadable(report.totalCena, useCommaDecimal), wCat, gridLineColor, MaterialTheme.colorScheme.onSecondaryContainer, FontWeight.Bold, TextAlign.End)
            ExcelCell(DateFormats.formatAmountReadable(report.totalParqueo, useCommaDecimal), wCat, gridLineColor, MaterialTheme.colorScheme.onSecondaryContainer, FontWeight.Bold, TextAlign.End)
            ExcelCell(DateFormats.formatAmountReadable(report.totalEstadia, useCommaDecimal), wCat, gridLineColor, MaterialTheme.colorScheme.onSecondaryContainer, FontWeight.Bold, TextAlign.End)
        }

        Row {
            ExcelCell(
                text = "Total a pagar",
                width = wCuenta + wRequest + wFecha,
                borderColor = gridLineColor,
                textColor = Color.White,
                weight = FontWeight.ExtraBold,
                align = TextAlign.End,
                background = Color(0xFF0D6B68)
            )
            ExcelCell(
                text = DateFormats.formatAmountReadable(report.grandTotal, useCommaDecimal),
                width = wCat,
                borderColor = gridLineColor,
                textColor = Color.White,
                weight = FontWeight.ExtraBold,
                align = TextAlign.End,
                background = ViatiqNavy
            )
            ExcelCell("", wCat * 4, gridLineColor, Color.White, FontWeight.Normal, TextAlign.End, background = Color(0xFF0D6B68))
        }
    }
}

@Composable
private fun DetailExcelTable(
    report: ExcelReportData,
    useCommaDecimal: Boolean,
    gridLineColor: Color,
    zebraBg: Color,
    onPreviewImage: (String) -> Unit
) {
    val wFecha = 110.dp
    val wCuenta = 104.dp
    val wRequest = 196.dp
    val wCat = 104.dp
    val wMonto = 110.dp
    val wNota = 170.dp

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, gridLineColor, RoundedCornerShape(8.dp))
    ) {
        Row(modifier = Modifier.background(ViatiqNavy)) {
            ExcelCell("Fecha", wFecha, gridLineColor, Color.White, FontWeight.Bold, TextAlign.Start)
            ExcelCell("Cuenta", wCuenta, gridLineColor, Color.White, FontWeight.Bold, TextAlign.Start)
            ExcelCell("Request", wRequest, gridLineColor, Color.White, FontWeight.Bold, TextAlign.Start)
            ExcelCell("Categoría", wCat, gridLineColor, Color.White, FontWeight.Bold, TextAlign.Start)
            ExcelCell("Monto", wMonto, gridLineColor, Color.White, FontWeight.Bold, TextAlign.End)
            ExcelCell("Nota (toca p/ foto)", wNota, gridLineColor, Color.White, FontWeight.Bold, TextAlign.Start)
        }

        report.detailRecords.forEachIndexed { idx, rec ->
            val bg = if (idx % 2 == 1) zebraBg else Color.Transparent
            Row(
                modifier = Modifier
                    .background(bg)
                    .clickable(enabled = rec.imagePath.isNotBlank()) { onPreviewImage(rec.imagePath) }
            ) {
                ExcelCell(DateFormats.toDisplayDate(rec.date), wFecha, gridLineColor, MaterialTheme.colorScheme.onSurface, FontWeight.Normal, TextAlign.Start)
                ExcelCell(rec.account, wCuenta, gridLineColor, MaterialTheme.colorScheme.onSurface, FontWeight.Normal, TextAlign.Start)
                ExcelCell(rec.requestCode, wRequest, gridLineColor, MaterialTheme.colorScheme.onSurface, FontWeight.Normal, TextAlign.Start)
                ExcelCell(rec.category.label, wCat, gridLineColor, MaterialTheme.colorScheme.onSurface, FontWeight.Normal, TextAlign.Start)
                ExcelCell(DateFormats.formatAmountReadable(rec.amount, useCommaDecimal), wMonto, gridLineColor, MaterialTheme.colorScheme.onSurface, FontWeight.SemiBold, TextAlign.End)
                ExcelCell(rec.note, wNota, gridLineColor, MaterialTheme.colorScheme.onSurfaceVariant, FontWeight.Normal, TextAlign.Start)
            }
        }

        Row {
            ExcelCell(
                text = "Total general",
                width = wFecha + wCuenta + wRequest + wCat,
                borderColor = gridLineColor,
                textColor = Color.White,
                weight = FontWeight.ExtraBold,
                align = TextAlign.End,
                background = Color(0xFF0D6B68)
            )
            ExcelCell(
                text = DateFormats.formatAmountReadable(report.grandTotal, useCommaDecimal),
                width = wMonto,
                borderColor = gridLineColor,
                textColor = Color.White,
                weight = FontWeight.ExtraBold,
                align = TextAlign.End,
                background = ViatiqNavy
            )
            ExcelCell("", wNota, gridLineColor, Color.White, FontWeight.Normal, TextAlign.Start, background = Color(0xFF0D6B68))
        }
    }
}

@Composable
private fun ExcelCell(
    text: String,
    width: Dp,
    borderColor: Color,
    textColor: Color,
    weight: FontWeight,
    align: TextAlign,
    background: Color = Color.Transparent
) {
    Box(
        modifier = Modifier
            .width(width)
            .height(38.dp)
            .background(background)
            .border(0.5.dp, borderColor)
            .padding(horizontal = 8.dp),
        contentAlignment = when (align) {
            TextAlign.End -> Alignment.CenterEnd
            TextAlign.Center -> Alignment.Center
            else -> Alignment.CenterStart
        }
    ) {
        Text(
            text = text,
            color = textColor,
            fontWeight = weight,
            textAlign = align,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatOptional(amount: Double, useCommaDecimal: Boolean): String =
    if (amount == 0.0) "" else DateFormats.formatAmountReadable(amount, useCommaDecimal)
