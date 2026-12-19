package com.viatiq.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.viatiq.app.model.DateFormats
import com.viatiq.app.model.ExpenseCategory
import com.viatiq.app.model.InvoiceRecord
import com.viatiq.app.model.ThemeMode
import com.viatiq.app.ui.ViatiqUiState
import com.viatiq.app.ui.components.InvoiceThumbnail
import com.viatiq.app.ui.components.SettingsDialog
import com.viatiq.app.ui.components.ViatiqLogoMark
import com.viatiq.app.ui.components.accentColor
import com.viatiq.app.ui.components.icon
import com.viatiq.app.ui.theme.ViatiqNavy
import com.viatiq.app.ui.theme.ViatiqTeal
import com.viatiq.app.ui.theme.ViatiqTealBright

@Composable
fun HomeScreen(
    state: ViatiqUiState,
    onCaptureCamera: () -> Unit,
    onPickGallery: () -> Unit,
    onAddManual: () -> Unit,
    onOpenExcelPreview: () -> Unit,
    onOpenHistory: () -> Unit,
    onEditInvoice: (InvoiceRecord) -> Unit,
    onDeleteInvoice: (InvoiceRecord) -> Unit,
    onPreviewImage: (String) -> Unit,
    onSelectFilter: (ExpenseCategory?) -> Unit,
    onCycleTheme: () -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onCurrencyChange: (String) -> Unit,
    onCommaDecimalChange: (Boolean) -> Unit,
    onCheckUpdates: () -> Unit
) {
    var showSettings by remember { mutableStateOf(false) }
    val report = remember(state.invoices) { state.reportData }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Top Brand Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ViatiqLogoMark(size = 42.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Viátiq",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Control inteligente de facturas",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(onClick = onOpenHistory) {
                    if (state.batches.isNotEmpty()) {
                        BadgedBox(
                            badge = {
                                Badge(
                                    containerColor = ViatiqTeal,
                                    contentColor = Color.White
                                ) {
                                    Text(state.batches.size.toString())
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderCopy,
                                contentDescription = "Reportes creados",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.FolderCopy,
                            contentDescription = "Reportes creados",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                IconButton(onClick = onCheckUpdates) {
                    if (state.availableUpdate != null) {
                        BadgedBox(
                            badge = {
                                Badge(
                                    containerColor = ViatiqTealBright,
                                    modifier = Modifier.size(9.dp)
                                )
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SystemUpdate,
                                contentDescription = "Actualizar app",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = "Buscar actualizaciones",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                IconButton(onClick = onCycleTheme) {
                    val icon = when (state.themeMode) {
                        ThemeMode.SYSTEM -> Icons.Rounded.AutoMode
                        ThemeMode.LIGHT -> Icons.Rounded.LightMode
                        ThemeMode.DARK -> Icons.Rounded.DarkMode
                    }
                    Icon(
                        imageVector = icon,
                        contentDescription = "Cambiar tema (${state.themeMode.label})",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(onClick = { showSettings = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Ajustes",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Main scrollable body (responsive centered max width for tablets/foldables)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.TopCenter
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 720.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 108.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Hero KPI Summary Card
                    item {
                        HeroSummaryCard(
                            totalAmount = report.grandTotal,
                            invoiceCount = state.invoices.size,
                            dayCount = report.summaryRows.map { it.date }.distinct().size,
                            currencySymbol = state.currencySymbol,
                            useCommaDecimal = state.useCommaDecimal,
                            onOpenExcel = onOpenExcelPreview
                        )
                    }

                    // Filter Strip (only shown when there are invoices)
                    if (state.invoices.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = state.selectedFilter == null,
                                    onClick = { onSelectFilter(null) },
                                    label = { Text("Todas (${state.invoices.size})") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                )
                                ExpenseCategory.entries.forEach { cat ->
                                    val count = state.invoices.count { it.category == cat }
                                    if (count > 0) {
                                        FilterChip(
                                            selected = state.selectedFilter == cat,
                                            onClick = { onSelectFilter(cat) },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = cat.icon(),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp),
                                                    tint = if (state.selectedFilter == cat) cat.accentColor() else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            },
                                            label = { Text("${cat.label} ($count)") }
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Facturas registradas",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${state.filteredInvoices.size} visibles",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Empty State or Invoice List
                    if (state.invoices.isEmpty()) {
                        item {
                            EmptyInvoicesState(
                                onCaptureCamera = onCaptureCamera,
                                onPickGallery = onPickGallery,
                                onAddManual = onAddManual
                            )
                        }
                    } else if (state.filteredInvoices.isEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "No hay facturas en esta categoría todavía.",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    textAlign = TextAlign.Center,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(state.filteredInvoices, key = { it.id }) { record ->
                            InvoiceListCard(
                                record = record,
                                currencySymbol = state.currencySymbol,
                                useCommaDecimal = state.useCommaDecimal,
                                onClick = { onEditInvoice(record) },
                                onDelete = { onDeleteInvoice(record) },
                                onThumbnailClick = {
                                    if (record.imagePath.isNotBlank()) {
                                        onPreviewImage(record.imagePath)
                                    } else {
                                        onEditInvoice(record)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        // Docked Bottom Action Bar (adapts smoothly to narrow and wide phones)
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 12.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(
                    onClick = onPickGallery,
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = "Importar desde galería"
                    )
                }

                Button(
                    onClick = onCaptureCamera,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ViatiqTeal,
                        contentColor = Color.White
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CameraAlt,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Capturar factura",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Bold
                    )
                }

                BadgedBox(
                    badge = {
                        if (state.invoices.isNotEmpty()) {
                            Badge(
                                containerColor = ViatiqNavy,
                                contentColor = Color.White
                            ) {
                                Text(state.invoices.size.toString())
                            }
                        }
                    }
                ) {
                    FilledTonalButton(
                        onClick = onOpenExcelPreview,
                        modifier = Modifier.height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TableChart,
                            contentDescription = "Generar Excel",
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Excel", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }

    if (showSettings) {
        SettingsDialog(
            themeMode = state.themeMode,
            currencySymbol = state.currencySymbol,
            useCommaDecimal = state.useCommaDecimal,
            onThemeModeChange = onThemeModeChange,
            onCurrencyChange = onCurrencyChange,
            onCommaDecimalChange = onCommaDecimalChange,
            onCheckUpdates = onCheckUpdates,
            onDismiss = { showSettings = false }
        )
    }
}

@Composable
private fun HeroSummaryCard(
    totalAmount: Double,
    invoiceCount: Int,
    dayCount: Int,
    currencySymbol: String,
    useCommaDecimal: Boolean,
    onOpenExcel: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(ViatiqNavy, Color(0xFF0E3B52), Color(0xFF0D6B68))
                )
            )
            .clickable(enabled = invoiceCount > 0) { onOpenExcel() }
            .padding(22.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "TOTAL A PAGAR",
                    color = Color.White.copy(alpha = 0.72f),
                    style = MaterialTheme.typography.labelMedium,
                    letterSpacing = 1.1.sp,
                    fontWeight = FontWeight.Bold
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (invoiceCount == 0) "Listo para iniciar" else "$invoiceCount factura${if (invoiceCount == 1) "" else "s"}",
                        color = Color(0xFF99F6E4),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Text(
                text = DateFormats.formatAmountWithSymbol(totalAmount, currencySymbol, useCommaDecimal),
                color = Color.White,
                style = MaterialTheme.typography.headlineLarge.copy(fontSize = 34.sp),
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (dayCount == 0) {
                        "Toma fotos en máxima calidad nativa"
                    } else {
                        "$dayCount día${if (dayCount == 1) "" else "s"} agrupado${if (dayCount == 1) "" else "s"} para Excel"
                    },
                    color = Color.White.copy(alpha = 0.80f),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )

                if (invoiceCount > 0) {
                    Text(
                        text = "Ver Excel →",
                        color = ViatiqTealBright,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyInvoicesState(
    onCaptureCamera: () -> Unit,
    onPickGallery: () -> Unit,
    onAddManual: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ReceiptLong,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(34.dp)
                )
            }

            Text(
                text = "Aún no tienes facturas",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Text(
                text = "Usa la cámara original de tu celular para capturar facturas de desayuno, almuerzo, cena, parqueo o estadía. Viátiq detecta la fecha y genera tu Excel listo para enviar.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onPickGallery,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Galería", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onAddManual,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Manual", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun InvoiceListCard(
    record: InvoiceRecord,
    currencySymbol: String,
    useCommaDecimal: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onThumbnailClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp)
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
                modifier = Modifier.size(58.dp),
                onClick = onThumbnailClick
            )

            Spacer(Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(record.category.accentColor().copy(alpha = 0.16f))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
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
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Text(
                    text = record.requestCode,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = buildString {
                        append(record.account)
                        if (record.note.isNotBlank()) {
                            append(" • ")
                            append(record.note)
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.width(8.dp))

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = DateFormats.formatAmountWithSymbol(record.amount, currencySymbol, useCommaDecimal),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Eliminar factura",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
