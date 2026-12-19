package com.viatiq.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DinnerDining
import androidx.compose.material.icons.rounded.FreeBreakfast
import androidx.compose.material.icons.rounded.Hotel
import androidx.compose.material.icons.rounded.LocalParking
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.viatiq.app.data.MediaStorage
import com.viatiq.app.model.ExpenseCategory
import com.viatiq.app.model.ThemeMode
import com.viatiq.app.ui.theme.CatBreakfast
import com.viatiq.app.ui.theme.CatDinner
import com.viatiq.app.ui.theme.CatLunch
import com.viatiq.app.ui.theme.CatParking
import com.viatiq.app.ui.theme.CatStay

fun ExpenseCategory.icon(): ImageVector = when (this) {
    ExpenseCategory.DESAYUNO -> Icons.Rounded.FreeBreakfast
    ExpenseCategory.ALMUERZO -> Icons.Rounded.Restaurant
    ExpenseCategory.CENA -> Icons.Rounded.DinnerDining
    ExpenseCategory.PARQUEO -> Icons.Rounded.LocalParking
    ExpenseCategory.ESTADIA -> Icons.Rounded.Hotel
}

fun ExpenseCategory.accentColor(): Color = when (this) {
    ExpenseCategory.DESAYUNO -> CatBreakfast
    ExpenseCategory.ALMUERZO -> CatLunch
    ExpenseCategory.CENA -> CatDinner
    ExpenseCategory.PARQUEO -> CatParking
    ExpenseCategory.ESTADIA -> CatStay
}

@Composable
fun InvoiceThumbnail(
    imagePath: String,
    category: ExpenseCategory,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    var bitmap by remember(imagePath) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(imagePath) {
        bitmap = if (imagePath.isNotBlank()) {
            MediaStorage.loadDisplayBitmap(imagePath, maxDimensionPx = 280)
        } else null
    }

    val clickableMod = if (onClick != null) modifier.clickable { onClick() } else modifier

    Box(
        modifier = clickableMod
            .clip(RoundedCornerShape(14.dp))
            .background(category.accentColor().copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Factura ${category.label}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = category.icon(),
                contentDescription = category.label,
                tint = category.accentColor(),
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

/**
 * Full-screen pinch-to-zoom image viewer so users can verify fine receipt details
 * (date, decimals, tax) at full clarity.
 */
@Composable
fun FullScreenImageDialog(
    imagePath: String,
    onDismiss: () -> Unit
) {
    var bitmap by remember(imagePath) { mutableStateOf<Bitmap?>(null) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(imagePath) {
        bitmap = MediaStorage.loadDisplayBitmap(imagePath, maxDimensionPx = 2200)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.96f))
        ) {
            val bmp = bitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Factura completa",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 4.5f)
                                scale = newScale
                                offset = if (newScale > 1f) {
                                    offset + pan
                                } else {
                                    Offset.Zero
                                }
                            }
                        }
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.ReceiptLong,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.5f),
                    modifier = Modifier
                        .size(64.dp)
                        .align(Alignment.Center)
                )
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.6f))
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Cerrar", tint = Color.White)
            }

            Text(
                text = "Pellizca para hacer zoom y revisar la factura",
                color = Color.White.copy(alpha = 0.78f),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 28.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
fun SettingsDialog(
    themeMode: ThemeMode,
    currencySymbol: String,
    useCommaDecimal: Boolean,
    onThemeModeChange: (ThemeMode) -> Unit,
    onCurrencyChange: (String) -> Unit,
    onCommaDecimalChange: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val currencies = listOf("" to "Sin símbolo", "₡" to "₡ CRC", "$" to "$ USD", "€" to "€ EUR")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Apariencia y formato", fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Tema de la app",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = themeMode == mode,
                                onClick = { onThemeModeChange(mode) },
                                label = { Text(mode.label, maxLines = 1) }
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Moneda visual (en pantalla)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        currencies.take(2).forEach { (sym, label) ->
                            FilterChip(
                                selected = currencySymbol == sym,
                                onClick = { onCurrencyChange(sym) },
                                label = { Text(label) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        currencies.drop(2).forEach { (sym, label) ->
                            FilterChip(
                                selected = currencySymbol == sym,
                                onClick = { onCurrencyChange(sym) },
                                label = { Text(label) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Coma decimal en vista previa", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            if (useCommaDecimal) "Ejemplo: 2112,83" else "Ejemplo: 2112.83",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = useCommaDecimal, onCheckedChange = onCommaDecimalChange)
                }

                Spacer(Modifier.height(2.dp))
                Text(
                    "Viátiq v1.0.0 • OCR offline con ML Kit • Excel (.xlsx) nativo con fórmulas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Listo")
            }
        }
    )
}
