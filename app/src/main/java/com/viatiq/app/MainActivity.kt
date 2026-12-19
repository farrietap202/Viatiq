package com.viatiq.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.viatiq.app.data.MediaStorage
import com.viatiq.app.ui.AppScreen
import com.viatiq.app.ui.ViatiqViewModel
import com.viatiq.app.ui.components.FullScreenImageDialog
import com.viatiq.app.ui.components.UpdateDialog
import com.viatiq.app.ui.screens.ExcelPreviewScreen
import com.viatiq.app.ui.screens.HomeScreen
import com.viatiq.app.ui.screens.InvoiceEditorScreen
import com.viatiq.app.ui.theme.ViatiqTheme
import com.viatiq.app.update.AppUpdater
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {
    private val viewModel: ViatiqViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            val snackbarHostState = remember { SnackbarHostState() }

            // Survives activity recreation on memory-constrained phones while camera app is open!
            var pendingCameraPath by rememberSaveable { mutableStateOf<String?>(null) }
            var replaceExistingPhoto by rememberSaveable { mutableStateOf(false) }

            val cameraLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.TakePicture()
            ) { success ->
                val path = pendingCameraPath
                pendingCameraPath = null
                if (success && !path.isNullOrBlank()) {
                    val tempFile = File(path)
                    if (tempFile.exists() && tempFile.length() > 0L) {
                        scope.launch {
                            val persisted = MediaStorage.persistCapturedFile(context, tempFile)
                            if (replaceExistingPhoto) {
                                viewModel.replaceEditorImageAndRescan(persisted)
                            } else {
                                viewModel.openNewInvoiceFromImage(persisted)
                            }
                        }
                    } else {
                        viewModel.showMessage("No se pudo guardar la fotografía. Intenta de nuevo.")
                    }
                } else if (!path.isNullOrBlank()) {
                    runCatching { File(path).delete() }
                }
            }

            fun launchNativeCamera(replaceCurrent: Boolean) {
                if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
                    viewModel.showMessage("Este dispositivo no tiene cámara disponible. Usa Galería.")
                    return
                }
                replaceExistingPhoto = replaceCurrent
                try {
                    val (file, uri) = MediaStorage.createCameraCaptureTarget(context)
                    pendingCameraPath = file.absolutePath
                    cameraLauncher.launch(uri)
                } catch (_: ActivityNotFoundException) {
                    pendingCameraPath = null
                    viewModel.showMessage("No se encontró una app de cámara nativa. Usa Galería.")
                } catch (e: Exception) {
                    pendingCameraPath = null
                    viewModel.showMessage("No se pudo abrir la cámara: ${e.message ?: "error desconocido"}")
                }
            }

            val cameraPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted) {
                    launchNativeCamera(replaceExistingPhoto)
                } else {
                    viewModel.showMessage("Permiso de cámara denegado. Puedes activarlo en Ajustes o usar Galería.")
                }
            }

            fun requestCameraAndCapture(replaceCurrent: Boolean) {
                replaceExistingPhoto = replaceCurrent
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) {
                    launchNativeCamera(replaceCurrent)
                } else {
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                }
            }

            val galleryLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.PickVisualMedia()
            ) { uri ->
                if (uri != null) {
                    scope.launch {
                        val persisted = MediaStorage.persistGalleryUri(context, uri)
                        if (persisted != null) {
                            if (replaceExistingPhoto && state.screen == AppScreen.Editor) {
                                viewModel.replaceEditorImageAndRescan(persisted)
                            } else {
                                viewModel.openNewInvoiceFromImage(persisted)
                            }
                        } else {
                            viewModel.showMessage("No se pudo cargar la imagen seleccionada.")
                        }
                    }
                }
            }

            fun pickFromGallery(replaceCurrent: Boolean) {
                replaceExistingPhoto = replaceCurrent
                galleryLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            }

            // System back handling
            BackHandler(enabled = state.screen != AppScreen.Home) {
                when (state.screen) {
                    AppScreen.Editor -> viewModel.cancelEditor()
                    AppScreen.ExcelPreview -> viewModel.navigateHome()
                    AppScreen.Home -> Unit
                }
            }

            // Snackbar notifications with Undo for deleted invoices
            LaunchedEffect(state.snackbarMessage) {
                val msg = state.snackbarMessage ?: return@LaunchedEffect
                val canUndo = msg == "Factura eliminada" && state.lastDeletedInvoice != null
                val result = snackbarHostState.showSnackbar(
                    message = msg,
                    actionLabel = if (canUndo) "Deshacer" else null,
                    duration = if (canUndo) SnackbarDuration.Long else SnackbarDuration.Short
                )
                if (result == SnackbarResult.ActionPerformed && canUndo) {
                    viewModel.undoLastDelete()
                }
                viewModel.clearMessage()
            }

            ViatiqTheme(themeMode = state.themeMode) {
                Box(modifier = Modifier.fillMaxSize()) {
                    when (state.screen) {
                        AppScreen.Home -> HomeScreen(
                            state = state,
                            onCaptureCamera = { requestCameraAndCapture(replaceCurrent = false) },
                            onPickGallery = { pickFromGallery(replaceCurrent = false) },
                            onAddManual = { viewModel.openManualInvoiceEditor() },
                            onOpenExcelPreview = { viewModel.openExcelPreview() },
                            onEditInvoice = { viewModel.openEditInvoice(it) },
                            onDeleteInvoice = { viewModel.deleteInvoice(it) },
                            onPreviewImage = { viewModel.showImagePreview(it) },
                            onSelectFilter = { viewModel.setFilter(it) },
                            onCycleTheme = { viewModel.cycleThemeQuick() },
                            onThemeModeChange = { viewModel.setThemeMode(it) },
                            onCurrencyChange = { viewModel.setCurrencySymbol(it) },
                            onCommaDecimalChange = { viewModel.setUseCommaDecimal(it) },
                            onCheckUpdates = { viewModel.onUpdateButtonClicked() }
                        )

                        AppScreen.Editor -> InvoiceEditorScreen(
                            editor = state.editor,
                            currencySymbol = state.currencySymbol,
                            useCommaDecimal = state.useCommaDecimal,
                            onBack = { viewModel.cancelEditor() },
                            onRetakeCamera = { requestCameraAndCapture(replaceCurrent = true) },
                            onPickGallery = { pickFromGallery(replaceCurrent = true) },
                            onPreviewImage = { viewModel.showImagePreview(it) },
                            onDateChange = { viewModel.updateEditorDate(it) },
                            onCategoryChange = { viewModel.updateEditorCategory(it) },
                            onAccountModeChange = { viewModel.updateAccountMode(it) },
                            onCustomAccountChange = { viewModel.updateCustomAccount(it) },
                            onRequestCodeChange = { viewModel.updateRequestCode(it) },
                            onRestoreAutoRequest = { viewModel.restoreAutoAbbottRequest() },
                            onAmountChange = { viewModel.updateAmountInput(it) },
                            onNoteChange = { viewModel.updateNote(it) },
                            onSave = { viewModel.saveEditorInvoice() }
                        )

                        AppScreen.ExcelPreview -> ExcelPreviewScreen(
                            report = state.reportData,
                            fileName = state.excelFileName,
                            useCommaDecimal = state.useCommaDecimal,
                            onFileNameChange = { viewModel.updateExcelFileName(it) },
                            onBack = { viewModel.navigateHome() },
                            onClearAll = { viewModel.clearAllInvoices() },
                            onShowMessage = { viewModel.showMessage(it) }
                        )
                    }

                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 86.dp)
                    )

                    state.previewImagePath?.let { path ->
                        FullScreenImageDialog(
                            imagePath = path,
                            onDismiss = { viewModel.dismissImagePreview() }
                        )
                    }

                    UpdateDialog(
                        state = state.updateState,
                        onDownloadAndInstall = { viewModel.downloadAndInstallUpdate() },
                        onOpenInstallPermission = {
                            AppUpdater.openInstallPermissionSettings(context)
                        },
                        onInstallNow = { viewModel.retryInstallUpdate() },
                        onCancelDownload = { viewModel.cancelUpdateDownload() },
                        onRetryCheck = { viewModel.checkForUpdates(silent = false) },
                        onDismiss = { viewModel.dismissUpdateDialog() }
                    )
                }
            }
        }
    }
}
