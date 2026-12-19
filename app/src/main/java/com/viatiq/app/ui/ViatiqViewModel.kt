package com.viatiq.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.viatiq.app.BuildConfig
import com.viatiq.app.ViatiqApp
import com.viatiq.app.data.MediaStorage
import com.viatiq.app.model.AccountMode
import com.viatiq.app.model.DateFormats
import com.viatiq.app.model.ExcelReportData
import com.viatiq.app.model.ExpenseCategory
import com.viatiq.app.model.InvoiceRecord
import com.viatiq.app.model.ReportBatch
import com.viatiq.app.model.ThemeMode
import com.viatiq.app.model.ViatiqConstants
import com.viatiq.app.ocr.InvoiceOcrProcessor
import com.viatiq.app.update.AppUpdater
import com.viatiq.app.update.ReleaseInfo
import com.viatiq.app.update.UpdateUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

sealed interface AppScreen {
    data object Home : AppScreen
    data object Editor : AppScreen
    data object ExcelPreview : AppScreen
    data object History : AppScreen
}

data class EditorState(
    val editingId: Long? = null,
    val targetBatchId: Long? = null, // null = active draft; >0 = adding/editing inside a Creados report
    val imagePath: String = "",
    val date: LocalDate = LocalDate.now(),
    val dateAutoDetected: Boolean = false,
    val category: ExpenseCategory = ExpenseCategory.ALMUERZO,
    val accountMode: AccountMode = AccountMode.ABBOTT,
    val customAccount: String = "",
    val requestCode: String = DateFormats.toAbbottRequest(LocalDate.now()),
    val requestManuallyEdited: Boolean = false,
    val amountInput: String = "",
    val amountAutoDetected: Boolean = false,
    val detectedAmountRaw: String? = null,
    val note: String = "",
    val isScanningOcr: Boolean = false,
    val ocrStatusMessage: String = "",
    val validationError: String? = null
) {
    val effectiveAccount: String
        get() = if (accountMode == AccountMode.ABBOTT) ViatiqConstants.DEFAULT_ACCOUNT else customAccount.trim()
}

data class ViatiqUiState(
    val screen: AppScreen = AppScreen.Home,
    val invoices: List<InvoiceRecord> = emptyList(),
    val batches: List<ReportBatch> = emptyList(),
    val viewingBatch: ReportBatch? = null,
    val viewingBatchInvoices: List<InvoiceRecord> = emptyList(),
    val selectedFilter: ExpenseCategory? = null,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val currencySymbol: String = "",
    val useCommaDecimal: Boolean = false,
    val editor: EditorState = EditorState(),
    val excelFileName: String = defaultExcelFileName(),
    val archivedNoticeTitle: String? = null,
    val snackbarMessage: String? = null,
    val lastDeletedInvoice: InvoiceRecord? = null,
    val previewImagePath: String? = null,
    val updateState: UpdateUiState = UpdateUiState.Hidden,
    val availableUpdate: ReleaseInfo? = null
) {
    val filteredInvoices: List<InvoiceRecord>
        get() = if (selectedFilter == null) invoices else invoices.filter { it.category == selectedFilter }

    val reportData: ExcelReportData
        get() = ExcelReportData.fromInvoices(invoices)

    val previewReportData: ExcelReportData
        get() = if (viewingBatch != null) {
            ExcelReportData.fromInvoices(viewingBatchInvoices)
        } else {
            reportData
        }

    val isViewingArchivedBatch: Boolean
        get() = viewingBatch != null

    companion object {
        fun defaultExcelFileName(): String {
            val today = LocalDate.now()
            return "Viatiq_ABBOTT_${DateFormats.toIso(today)}"
        }
    }
}

class ViatiqViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ViatiqApp
    private val db = app.database
    private val prefs = app.preferences

    private val _uiState = MutableStateFlow(
        ViatiqUiState(
            themeMode = prefs.getThemeMode(),
            currencySymbol = prefs.getCurrencySymbol(),
            useCommaDecimal = prefs.getUseCommaDecimal()
        )
    )
    val uiState: StateFlow<ViatiqUiState> = _uiState.asStateFlow()
    private var updateDownloadJob: Job? = null

    init {
        refreshInvoices()
        checkForUpdates(silent = true)
    }

    fun checkForUpdates(silent: Boolean = false) {
        if (!silent) {
            _uiState.update { it.copy(updateState = UpdateUiState.Checking) }
        }
        viewModelScope.launch {
            val result = AppUpdater.checkLatestRelease()
            result.onSuccess { release ->
                if (release != null) {
                    _uiState.update {
                        it.copy(
                            availableUpdate = release,
                            updateState = if (silent) it.updateState else UpdateUiState.Available(
                                release = release,
                                currentVersion = BuildConfig.VERSION_NAME
                            )
                        )
                    }
                    if (silent) {
                        showMessage("Nueva versión disponible: v${release.versionName}")
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            availableUpdate = null,
                            updateState = if (silent) it.updateState else UpdateUiState.UpToDate(
                                currentVersion = BuildConfig.VERSION_NAME
                            )
                        )
                    }
                }
            }.onFailure { err ->
                if (!silent) {
                    _uiState.update {
                        it.copy(
                            updateState = UpdateUiState.Error(
                                err.message ?: "Verifica tu conexión a internet e intenta de nuevo."
                            )
                        )
                    }
                }
            }
        }
    }

    fun onUpdateButtonClicked() {
        val pending = _uiState.value.availableUpdate
        if (pending != null) {
            _uiState.update {
                it.copy(
                    updateState = UpdateUiState.Available(
                        release = pending,
                        currentVersion = BuildConfig.VERSION_NAME
                    )
                )
            }
        } else {
            checkForUpdates(silent = false)
        }
    }

    fun downloadAndInstallUpdate() {
        val current = _uiState.value.updateState
        val release = when (current) {
            is UpdateUiState.Available -> current.release
            else -> _uiState.value.availableUpdate ?: return
        }

        updateDownloadJob?.cancel()
        _uiState.update {
            it.copy(
                updateState = UpdateUiState.Downloading(
                    release = release,
                    downloadedBytes = 0L,
                    totalBytes = release.apkSizeBytes,
                    progressFraction = 0f
                )
            )
        }

        updateDownloadJob = viewModelScope.launch {
            val result = AppUpdater.downloadApk(app, release) { downloaded, total, fraction ->
                _uiState.update {
                    if (it.updateState is UpdateUiState.Downloading) {
                        it.copy(
                            updateState = UpdateUiState.Downloading(
                                release = release,
                                downloadedBytes = downloaded,
                                totalBytes = total,
                                progressFraction = fraction
                            )
                        )
                    } else it
                }
            }

            result.onSuccess { apkFile ->
                proceedToInstallApk(release, apkFile)
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) return@onFailure
                _uiState.update {
                    it.copy(
                        updateState = UpdateUiState.Error(
                            err.message ?: "Error al descargar la actualización."
                        )
                    )
                }
            }
        }
    }

    private fun proceedToInstallApk(release: ReleaseInfo, apkFile: File) {
        if (!AppUpdater.canInstallPackages(app)) {
            _uiState.update {
                it.copy(updateState = UpdateUiState.NeedsInstallPermission(release, apkFile))
            }
            return
        }
        val launchRes = AppUpdater.launchApkInstaller(app, apkFile)
        launchRes.onSuccess {
            _uiState.update {
                it.copy(updateState = UpdateUiState.ReadyToInstall(release, apkFile))
            }
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    updateState = UpdateUiState.Error(
                        "No se pudo abrir el instalador: ${err.message ?: "error desconocido"}"
                    )
                )
            }
        }
    }

    fun retryInstallUpdate() {
        when (val st = _uiState.value.updateState) {
            is UpdateUiState.NeedsInstallPermission -> proceedToInstallApk(st.release, st.apkFile)
            is UpdateUiState.ReadyToInstall -> proceedToInstallApk(st.release, st.apkFile)
            else -> Unit
        }
    }

    fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        _uiState.update { it.copy(updateState = UpdateUiState.Hidden) }
    }

    fun dismissUpdateDialog() {
        _uiState.update { it.copy(updateState = UpdateUiState.Hidden) }
    }

    fun refreshInvoices() {
        viewModelScope.launch {
            val items = db.getActiveInvoices()
            val batches = db.getAllBatches()
            _uiState.update { it.copy(invoices = items, batches = batches) }
        }
    }

    fun cycleThemeQuick() {
        val next = when (_uiState.value.themeMode) {
            ThemeMode.SYSTEM -> ThemeMode.LIGHT
            ThemeMode.LIGHT -> ThemeMode.DARK
            ThemeMode.DARK -> ThemeMode.SYSTEM
        }
        setThemeMode(next)
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.setThemeMode(mode)
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun setCurrencySymbol(symbol: String) {
        prefs.setCurrencySymbol(symbol)
        _uiState.update { it.copy(currencySymbol = symbol) }
    }

    fun setUseCommaDecimal(useComma: Boolean) {
        prefs.setUseCommaDecimal(useComma)
        _uiState.update { it.copy(useCommaDecimal = useComma) }
    }

    fun setFilter(category: ExpenseCategory?) {
        _uiState.update {
            it.copy(selectedFilter = if (it.selectedFilter == category) null else category)
        }
    }

    fun openNewInvoiceFromImage(imagePath: String, targetBatchId: Long? = null) {
        val today = LocalDate.now()
        _uiState.update {
            it.copy(
                screen = AppScreen.Editor,
                editor = EditorState(
                    editingId = null,
                    targetBatchId = targetBatchId,
                    imagePath = imagePath,
                    date = today,
                    dateAutoDetected = false,
                    category = ExpenseCategory.ALMUERZO,
                    accountMode = AccountMode.ABBOTT,
                    customAccount = "",
                    requestCode = DateFormats.toAbbottRequest(today),
                    requestManuallyEdited = false,
                    amountInput = "",
                    amountAutoDetected = false,
                    note = "",
                    isScanningOcr = true,
                    ocrStatusMessage = "Analizando factura automáticamente..."
                )
            )
        }
        runOcr(imagePath)
    }

    fun openManualInvoiceEditor(targetBatchId: Long? = null) {
        val today = LocalDate.now()
        _uiState.update {
            it.copy(
                screen = AppScreen.Editor,
                editor = EditorState(
                    editingId = null,
                    targetBatchId = targetBatchId,
                    imagePath = "",
                    date = today,
                    dateAutoDetected = false,
                    category = ExpenseCategory.ALMUERZO,
                    accountMode = AccountMode.ABBOTT,
                    customAccount = "",
                    requestCode = DateFormats.toAbbottRequest(today),
                    requestManuallyEdited = false,
                    amountInput = "",
                    ocrStatusMessage = "Registro manual sin fotografía"
                )
            )
        }
    }

    fun openEditInvoice(record: InvoiceRecord) {
        val isAbbott = record.account.equals(ViatiqConstants.DEFAULT_ACCOUNT, ignoreCase = true)
        val autoReq = DateFormats.toAbbottRequest(record.date)
        _uiState.update {
            it.copy(
                screen = AppScreen.Editor,
                editor = EditorState(
                    editingId = record.id,
                    targetBatchId = record.batchId,
                    imagePath = record.imagePath,
                    date = record.date,
                    dateAutoDetected = record.dateAutoDetected,
                    category = record.category,
                    accountMode = if (isAbbott) AccountMode.ABBOTT else AccountMode.MANUAL,
                    customAccount = if (isAbbott) "" else record.account,
                    requestCode = record.requestCode,
                    requestManuallyEdited = isAbbott && record.requestCode != autoReq,
                    amountInput = if (record.amount > 0.0) DateFormats.formatAmount(record.amount, _uiState.value.useCommaDecimal) else "",
                    amountAutoDetected = record.amountAutoDetected,
                    note = record.note,
                    isScanningOcr = false,
                    ocrStatusMessage = if (record.dateAutoDetected) "Fecha detectada por OCR" else "Editando factura guardada"
                )
            )
        }
    }

    fun replaceEditorImageAndRescan(newImagePath: String) {
        val oldPath = _uiState.value.editor.imagePath
        val editingId = _uiState.value.editor.editingId
        if (editingId == null && oldPath.isNotBlank() && oldPath != newImagePath) {
            MediaStorage.deleteImageIfExists(oldPath)
        }
        _uiState.update {
            it.copy(
                editor = it.editor.copy(
                    imagePath = newImagePath,
                    isScanningOcr = true,
                    ocrStatusMessage = "Re-analizando nueva foto..."
                )
            )
        }
        runOcr(newImagePath)
    }

    private fun runOcr(imagePath: String) {
        viewModelScope.launch {
            val today = LocalDate.now()
            val result = InvoiceOcrProcessor.analyzeInvoiceImage(app, imagePath, today)
            _uiState.update { state ->
                // Only apply OCR if we're still inspecting the same image
                if (state.editor.imagePath != imagePath) return@update state

                val resolvedDate = result.detectedDate ?: today
                val updatedRequest = if (
                    state.editor.accountMode == AccountMode.ABBOTT &&
                    !state.editor.requestManuallyEdited
                ) {
                    DateFormats.toAbbottRequest(resolvedDate)
                } else {
                    state.editor.requestCode
                }

                val newAmountText = if (state.editor.amountInput.isBlank() && result.detectedAmount != null) {
                    DateFormats.formatAmount(result.detectedAmount, state.useCommaDecimal)
                } else {
                    state.editor.amountInput
                }

                val status = buildString {
                    append(if (result.detectedDate != null) "Fecha detectada" else "Fecha de hoy (verifica)")
                    if (result.detectedAmount != null) append(" • Monto sugerido")
                }

                state.copy(
                    editor = state.editor.copy(
                        date = resolvedDate,
                        dateAutoDetected = result.detectedDate != null,
                        requestCode = updatedRequest,
                        amountInput = newAmountText,
                        amountAutoDetected = result.detectedAmount != null && state.editor.amountInput.isBlank(),
                        detectedAmountRaw = if (result.detectedAmount != null && state.editor.amountInput.isBlank()) {
                            result.detectedAmountRaw
                        } else state.editor.detectedAmountRaw,
                        note = if (state.editor.note.isBlank() && !result.merchantHint.isNullOrBlank()) {
                            result.merchantHint
                        } else state.editor.note,
                        isScanningOcr = false,
                        ocrStatusMessage = status
                    )
                )
            }
        }
    }

    fun updateEditorDate(newDate: LocalDate) {
        _uiState.update { state ->
            val updatedRequest = if (
                state.editor.accountMode == AccountMode.ABBOTT &&
                !state.editor.requestManuallyEdited
            ) {
                DateFormats.toAbbottRequest(newDate)
            } else {
                state.editor.requestCode
            }
            state.copy(
                editor = state.editor.copy(
                    date = newDate,
                    dateAutoDetected = false,
                    requestCode = updatedRequest,
                    ocrStatusMessage = "Fecha ajustada manualmente"
                )
            )
        }
    }

    fun updateEditorCategory(category: ExpenseCategory) {
        _uiState.update { it.copy(editor = it.editor.copy(category = category)) }
    }

    fun updateAccountMode(mode: AccountMode) {
        _uiState.update { state ->
            val nextCustom = if (mode == AccountMode.MANUAL && state.editor.customAccount.isBlank()) {
                prefs.getLastCustomAccount()
            } else {
                state.editor.customAccount
            }
            val nextRequest = if (mode == AccountMode.ABBOTT) {
                DateFormats.toAbbottRequest(state.editor.date)
            } else {
                if (state.editor.requestCode == DateFormats.toAbbottRequest(state.editor.date)) "" else state.editor.requestCode
            }
            state.copy(
                editor = state.editor.copy(
                    accountMode = mode,
                    customAccount = nextCustom,
                    requestCode = nextRequest,
                    requestManuallyEdited = false,
                    validationError = null
                )
            )
        }
    }

    fun updateCustomAccount(value: String) {
        _uiState.update {
            it.copy(editor = it.editor.copy(customAccount = value, validationError = null))
        }
    }

    fun updateRequestCode(value: String) {
        _uiState.update {
            it.copy(
                editor = it.editor.copy(
                    requestCode = value,
                    requestManuallyEdited = true,
                    validationError = null
                )
            )
        }
    }

    fun restoreAutoAbbottRequest() {
        _uiState.update { state ->
            state.copy(
                editor = state.editor.copy(
                    requestCode = DateFormats.toAbbottRequest(state.editor.date),
                    requestManuallyEdited = false
                )
            )
        }
    }

    fun updateAmountInput(value: String) {
        // Keep only digits, comma, dot
        val sanitized = value.filter { it.isDigit() || it == ',' || it == '.' }
        _uiState.update {
            it.copy(editor = it.editor.copy(amountInput = sanitized, validationError = null))
        }
    }

    fun updateNote(value: String) {
        _uiState.update { it.copy(editor = it.editor.copy(note = value)) }
    }

    fun saveEditorInvoice() {
        val ed = _uiState.value.editor
        val account = ed.effectiveAccount
        if (account.isBlank()) {
            _uiState.update {
                it.copy(editor = it.editor.copy(validationError = "Escribe el nombre de la cuenta"))
            }
            return
        }

        val request = ed.requestCode.trim()
        if (request.isBlank()) {
            _uiState.update {
                it.copy(editor = it.editor.copy(validationError = "Escribe el código de Request"))
            }
            return
        }

        val amount = com.viatiq.app.ocr.InvoiceParser.parseFlexibleAmount(ed.amountInput)
        if (amount == null || amount <= 0.0) {
            _uiState.update {
                it.copy(editor = it.editor.copy(validationError = "Ingresa un monto mayor a 0"))
            }
            return
        }

        if (ed.accountMode == AccountMode.MANUAL) {
            prefs.setLastCustomAccount(account)
        }

        val record = InvoiceRecord(
            id = ed.editingId ?: 0L,
            date = ed.date,
            category = ed.category,
            account = account.uppercase(),
            requestCode = request,
            amount = amount,
            note = ed.note.trim(),
            imagePath = ed.imagePath,
            dateAutoDetected = ed.dateAutoDetected,
            amountAutoDetected = ed.amountAutoDetected,
            batchId = ed.targetBatchId
        )

        viewModelScope.launch {
            if (ed.editingId == null) {
                db.insertInvoice(record)
            } else {
                db.updateInvoice(record)
            }

            val batchId = ed.targetBatchId
            if (batchId != null) {
                // Saving into a created report inside "Creados"
                val updatedBatch = db.recalculateBatchTotals(batchId)
                val updatedBatchInvoices = db.getInvoicesForBatch(batchId)
                val allBatches = db.getAllBatches()
                _uiState.update {
                    it.copy(
                        batches = allBatches,
                        viewingBatch = updatedBatch ?: it.viewingBatch,
                        viewingBatchInvoices = updatedBatchInvoices,
                        screen = AppScreen.ExcelPreview,
                        snackbarMessage = if (ed.editingId == null) {
                            "Factura agregada al reporte"
                        } else {
                            "Factura actualizada en el reporte"
                        }
                    )
                }
            } else {
                val updated = db.getActiveInvoices()
                _uiState.update {
                    it.copy(
                        invoices = updated,
                        screen = AppScreen.Home,
                        snackbarMessage = if (ed.editingId == null) "Factura agregada al reporte" else "Factura actualizada"
                    )
                }
            }
        }
    }

    fun cancelEditor() {
        val ed = _uiState.value.editor
        // Clean orphan image if user discarded a brand new capture
        if (ed.editingId == null && ed.imagePath.isNotBlank()) {
            MediaStorage.deleteImageIfExists(ed.imagePath)
        }
        val backToBatch = ed.targetBatchId != null && _uiState.value.viewingBatch != null
        _uiState.update {
            it.copy(screen = if (backToBatch) AppScreen.ExcelPreview else AppScreen.Home)
        }
    }

    fun deleteInvoice(record: InvoiceRecord) {
        viewModelScope.launch {
            db.deleteInvoice(record.id)
            val batchId = record.batchId
            if (batchId != null) {
                MediaStorage.deleteImageIfExists(record.imagePath)
                val updatedBatch = db.recalculateBatchTotals(batchId)
                val updatedBatchInvoices = db.getInvoicesForBatch(batchId)
                val allBatches = db.getAllBatches()
                _uiState.update {
                    it.copy(
                        batches = allBatches,
                        viewingBatch = updatedBatch ?: it.viewingBatch,
                        viewingBatchInvoices = updatedBatchInvoices,
                        snackbarMessage = "Factura eliminada del reporte"
                    )
                }
            } else {
                val updated = db.getActiveInvoices()
                _uiState.update {
                    it.copy(
                        invoices = updated,
                        lastDeletedInvoice = record,
                        snackbarMessage = "Factura eliminada"
                    )
                }
            }
        }
    }

    fun undoLastDelete() {
        val deleted = _uiState.value.lastDeletedInvoice ?: return
        viewModelScope.launch {
            db.insertInvoice(deleted.copy(id = 0L, batchId = null))
            val updated = db.getActiveInvoices()
            _uiState.update {
                it.copy(
                    invoices = updated,
                    lastDeletedInvoice = null,
                    snackbarMessage = "Factura restaurada"
                )
            }
        }
    }

    fun clearAllInvoices() {
        viewModelScope.launch {
            val all = _uiState.value.invoices
            db.deleteActiveInvoices()
            all.forEach { MediaStorage.deleteImageIfExists(it.imagePath) }
            _uiState.update {
                it.copy(
                    invoices = emptyList(),
                    screen = AppScreen.Home,
                    snackbarMessage = "Lista limpia para un nuevo reporte"
                )
            }
        }
    }

    fun openExcelPreview() {
        if (_uiState.value.invoices.isEmpty()) {
            showMessage("Captura al menos una factura para generar el Excel")
            return
        }
        val firstAccount = _uiState.value.invoices
            .map { it.account.trim().uppercase() }
            .distinct()
            .singleOrNull() ?: "MultiCuenta"
        val suggested = "Viatiq_${firstAccount}_${DateFormats.toIso(LocalDate.now())}"
        _uiState.update {
            it.copy(
                viewingBatch = null,
                viewingBatchInvoices = emptyList(),
                screen = AppScreen.ExcelPreview,
                excelFileName = suggested
            )
        }
    }

    fun openHistory() {
        viewModelScope.launch {
            val batches = db.getAllBatches()
            _uiState.update {
                it.copy(
                    batches = batches,
                    viewingBatch = null,
                    viewingBatchInvoices = emptyList(),
                    screen = AppScreen.History
                )
            }
        }
    }

    fun openBatchPreview(batch: ReportBatch) {
        viewModelScope.launch {
            val batchInvoices = db.getInvoicesForBatch(batch.id)
            _uiState.update {
                it.copy(
                    viewingBatch = batch,
                    viewingBatchInvoices = batchInvoices,
                    excelFileName = batch.title,
                    screen = AppScreen.ExcelPreview
                )
            }
        }
    }

    fun deleteBatch(batch: ReportBatch) {
        viewModelScope.launch {
            val paths = db.deleteBatchAndReturnImagePaths(batch.id)
            paths.forEach { MediaStorage.deleteImageIfExists(it) }
            val batches = db.getAllBatches()
            _uiState.update {
                it.copy(
                    batches = batches,
                    snackbarMessage = "Reporte eliminado de Creados"
                )
            }
        }
    }

    /**
     * Triggered when user downloads the Excel (.xlsx with all embedded photos!).
     * - If active draft batch -> automatically saves into "Creados" and clears Home!
     * - If already viewing a batch in "Creados" -> refreshes its metadata & shows toast.
     */
    fun onExcelDownloaded(displayPath: String, fileName: String) {
        val state = _uiState.value
        if (state.isViewingArchivedBatch) {
            showMessage("Excel actualizado descargado en $displayPath")
            return
        }
        if (state.invoices.isEmpty()) return

        val title = state.excelFileName
            .trim()
            .removeSuffix(".xlsx")
            .ifBlank { ViatiqUiState.defaultExcelFileName() }
        val report = state.reportData
        val batch = ReportBatch(
            title = title,
            createdAtMillis = System.currentTimeMillis(),
            invoiceCount = state.invoices.size,
            grandTotal = report.grandTotal,
            excelFileName = fileName,
            pdfFileName = "",
            excelDisplayPath = displayPath,
            pdfDisplayPath = ""
        )

        viewModelScope.launch {
            db.archiveActiveInvoicesAsBatch(batch)
            val newBatches = db.getAllBatches()
            _uiState.update {
                it.copy(
                    invoices = emptyList(),
                    batches = newBatches,
                    selectedFilter = null,
                    archivedNoticeTitle = title,
                    screen = AppScreen.Home
                )
            }
        }
    }

    fun dismissArchivedNotice() {
        _uiState.update { it.copy(archivedNoticeTitle = null) }
    }

    fun updateExcelFileName(name: String) {
        _uiState.update { it.copy(excelFileName = name) }
    }

    fun navigateHome() {
        _uiState.update {
            it.copy(
                screen = AppScreen.Home,
                viewingBatch = null,
                viewingBatchInvoices = emptyList()
            )
        }
    }

    fun navigateBackFromPreview() {
        val fromArchive = _uiState.value.isViewingArchivedBatch
        if (fromArchive) {
            openHistory()
        } else {
            navigateHome()
        }
    }

    fun showImagePreview(path: String) {
        if (path.isNotBlank()) {
            _uiState.update { it.copy(previewImagePath = path) }
        }
    }

    fun dismissImagePreview() {
        _uiState.update { it.copy(previewImagePath = null) }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun clearMessage() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }
}
