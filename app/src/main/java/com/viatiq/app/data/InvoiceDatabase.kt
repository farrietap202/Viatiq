package com.viatiq.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.viatiq.app.model.DateFormats
import com.viatiq.app.model.ExpenseCategory
import com.viatiq.app.model.InvoiceRecord
import com.viatiq.app.model.ReportBatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class InvoiceDatabase(context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_BATCHES (
                $COL_B_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_B_TITLE TEXT NOT NULL,
                $COL_B_CREATED_AT INTEGER NOT NULL,
                $COL_B_COUNT INTEGER NOT NULL,
                $COL_B_TOTAL REAL NOT NULL,
                $COL_B_EXCEL_NAME TEXT NOT NULL DEFAULT '',
                $COL_B_PDF_NAME TEXT NOT NULL DEFAULT '',
                $COL_B_EXCEL_PATH TEXT NOT NULL DEFAULT '',
                $COL_B_PDF_PATH TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_INVOICES (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_DATE TEXT NOT NULL,
                $COL_CATEGORY TEXT NOT NULL,
                $COL_ACCOUNT TEXT NOT NULL,
                $COL_REQUEST TEXT NOT NULL,
                $COL_AMOUNT REAL NOT NULL,
                $COL_NOTE TEXT NOT NULL DEFAULT '',
                $COL_IMAGE_PATH TEXT NOT NULL DEFAULT '',
                $COL_DATE_AUTO INTEGER NOT NULL DEFAULT 0,
                $COL_AMOUNT_AUTO INTEGER NOT NULL DEFAULT 0,
                $COL_BATCH_ID INTEGER,
                $COL_CREATED_AT INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_invoices_date ON $TABLE_INVOICES($COL_DATE DESC)")
        db.execSQL("CREATE INDEX idx_invoices_batch ON $TABLE_INVOICES($COL_BATCH_ID)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $TABLE_BATCHES (
                    $COL_B_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                    $COL_B_TITLE TEXT NOT NULL,
                    $COL_B_CREATED_AT INTEGER NOT NULL,
                    $COL_B_COUNT INTEGER NOT NULL,
                    $COL_B_TOTAL REAL NOT NULL,
                    $COL_B_EXCEL_NAME TEXT NOT NULL DEFAULT '',
                    $COL_B_PDF_NAME TEXT NOT NULL DEFAULT '',
                    $COL_B_EXCEL_PATH TEXT NOT NULL DEFAULT '',
                    $COL_B_PDF_PATH TEXT NOT NULL DEFAULT ''
                )
                """.trimIndent()
            )
            runCatching {
                db.execSQL("ALTER TABLE $TABLE_INVOICES ADD COLUMN $COL_BATCH_ID INTEGER")
            }
            runCatching {
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_invoices_batch ON $TABLE_INVOICES($COL_BATCH_ID)")
            }
        }
    }

    /** Returns ONLY invoices belonging to the active (not yet archived) batch. */
    suspend fun getActiveInvoices(): List<InvoiceRecord> = withContext(Dispatchers.IO) {
        queryInvoices("$COL_BATCH_ID IS NULL", null)
    }

    /** Returns invoices linked strictly to a specific created ReportBatch. */
    suspend fun getInvoicesForBatch(batchId: Long): List<InvoiceRecord> = withContext(Dispatchers.IO) {
        queryInvoices("$COL_BATCH_ID = ?", arrayOf(batchId.toString()))
    }

    /** Returns all archived report batches newest first. */
    suspend fun getAllBatches(): List<ReportBatch> = withContext(Dispatchers.IO) {
        val list = mutableListOf<ReportBatch>()
        readableDatabase.query(
            TABLE_BATCHES,
            null,
            null,
            null,
            null,
            null,
            "$COL_B_CREATED_AT DESC"
        ).use { c ->
            val idIdx = c.getColumnIndexOrThrow(COL_B_ID)
            val titleIdx = c.getColumnIndexOrThrow(COL_B_TITLE)
            val createdIdx = c.getColumnIndexOrThrow(COL_B_CREATED_AT)
            val countIdx = c.getColumnIndexOrThrow(COL_B_COUNT)
            val totalIdx = c.getColumnIndexOrThrow(COL_B_TOTAL)
            val excelNameIdx = c.getColumnIndexOrThrow(COL_B_EXCEL_NAME)
            val pdfNameIdx = c.getColumnIndexOrThrow(COL_B_PDF_NAME)
            val excelPathIdx = c.getColumnIndexOrThrow(COL_B_EXCEL_PATH)
            val pdfPathIdx = c.getColumnIndexOrThrow(COL_B_PDF_PATH)

            while (c.moveToNext()) {
                list += ReportBatch(
                    id = c.getLong(idIdx),
                    title = c.getString(titleIdx),
                    createdAtMillis = c.getLong(createdIdx),
                    invoiceCount = c.getInt(countIdx),
                    grandTotal = c.getDouble(totalIdx),
                    excelFileName = c.getString(excelNameIdx),
                    pdfFileName = c.getString(pdfNameIdx),
                    excelDisplayPath = c.getString(excelPathIdx),
                    pdfDisplayPath = c.getString(pdfPathIdx)
                )
            }
        }
        list
    }

    /**
     * Atomically creates a ReportBatch linking every current active invoice
     * (Excel + PDF pair), clearing the active list for the next process.
     */
    suspend fun archiveActiveInvoicesAsBatch(batch: ReportBatch): Long = withContext(Dispatchers.IO) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val batchValues = ContentValues().apply {
                put(COL_B_TITLE, batch.title.trim())
                put(COL_B_CREATED_AT, batch.createdAtMillis)
                put(COL_B_COUNT, batch.invoiceCount)
                put(COL_B_TOTAL, batch.grandTotal)
                put(COL_B_EXCEL_NAME, batch.excelFileName)
                put(COL_B_PDF_NAME, batch.pdfFileName)
                put(COL_B_EXCEL_PATH, batch.excelDisplayPath)
                put(COL_B_PDF_PATH, batch.pdfDisplayPath)
            }
            val batchId = db.insertOrThrow(TABLE_BATCHES, null, batchValues)

            val linkValues = ContentValues().apply {
                put(COL_BATCH_ID, batchId)
            }
            db.update(TABLE_INVOICES, linkValues, "$COL_BATCH_ID IS NULL", null)
            db.setTransactionSuccessful()
            batchId
        } finally {
            db.endTransaction()
        }
    }

    suspend fun deleteBatchAndReturnImagePaths(batchId: Long): List<String> = withContext(Dispatchers.IO) {
        val db = writableDatabase
        val imagePaths = mutableListOf<String>()
        db.beginTransaction()
        try {
            db.query(
                TABLE_INVOICES,
                arrayOf(COL_IMAGE_PATH),
                "$COL_BATCH_ID = ?",
                arrayOf(batchId.toString()),
                null,
                null,
                null
            ).use { c ->
                val imgIdx = c.getColumnIndexOrThrow(COL_IMAGE_PATH)
                while (c.moveToNext()) {
                    val path = c.getString(imgIdx)
                    if (path.isNotBlank()) imagePaths += path
                }
            }
            db.delete(TABLE_INVOICES, "$COL_BATCH_ID = ?", arrayOf(batchId.toString()))
            db.delete(TABLE_BATCHES, "$COL_B_ID = ?", arrayOf(batchId.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        imagePaths
    }

    suspend fun insertInvoice(record: InvoiceRecord): Long = withContext(Dispatchers.IO) {
        writableDatabase.insertOrThrow(TABLE_INVOICES, null, record.toContentValues())
    }

    suspend fun updateInvoice(record: InvoiceRecord): Int = withContext(Dispatchers.IO) {
        writableDatabase.update(
            TABLE_INVOICES,
            record.toContentValues(),
            "$COL_ID = ?",
            arrayOf(record.id.toString())
        )
    }

    suspend fun deleteInvoice(id: Long): Int = withContext(Dispatchers.IO) {
        writableDatabase.delete(
            TABLE_INVOICES,
            "$COL_ID = ?",
            arrayOf(id.toString())
        )
    }

    suspend fun deleteActiveInvoices(): Int = withContext(Dispatchers.IO) {
        writableDatabase.delete(TABLE_INVOICES, "$COL_BATCH_ID IS NULL", null)
    }

    /**
     * Recalculates and persists invoiceCount + grandTotal for a created batch
     * whenever the user adds, edits, or deletes invoices inside "Creados".
     */
    suspend fun recalculateBatchTotals(batchId: Long): ReportBatch? = withContext(Dispatchers.IO) {
        val records = getInvoicesForBatch(batchId)
        val total = records.sumOf { it.amount }
        val count = records.size
        val values = ContentValues().apply {
            put(COL_B_COUNT, count)
            put(COL_B_TOTAL, kotlin.math.round(total * 100.0) / 100.0)
        }
        writableDatabase.update(TABLE_BATCHES, values, "$COL_B_ID = ?", arrayOf(batchId.toString()))
        getAllBatches().firstOrNull { it.id == batchId }
    }

    private fun queryInvoices(selection: String?, selectionArgs: Array<String>?): List<InvoiceRecord> {
        val list = mutableListOf<InvoiceRecord>()
        readableDatabase.query(
            TABLE_INVOICES,
            null,
            selection,
            selectionArgs,
            null,
            null,
            "$COL_DATE DESC, $COL_CREATED_AT DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list += cursor.toInvoiceRecord()
            }
        }
        return list
    }

    private fun Cursor.toInvoiceRecord(): InvoiceRecord {
        val batchIdx = getColumnIndexOrThrow(COL_BATCH_ID)
        return InvoiceRecord(
            id = getLong(getColumnIndexOrThrow(COL_ID)),
            date = DateFormats.fromIso(getString(getColumnIndexOrThrow(COL_DATE))),
            category = ExpenseCategory.fromNameOrDefault(getString(getColumnIndexOrThrow(COL_CATEGORY))),
            account = getString(getColumnIndexOrThrow(COL_ACCOUNT)),
            requestCode = getString(getColumnIndexOrThrow(COL_REQUEST)),
            amount = getDouble(getColumnIndexOrThrow(COL_AMOUNT)),
            note = getString(getColumnIndexOrThrow(COL_NOTE)),
            imagePath = getString(getColumnIndexOrThrow(COL_IMAGE_PATH)),
            dateAutoDetected = getInt(getColumnIndexOrThrow(COL_DATE_AUTO)) == 1,
            amountAutoDetected = getInt(getColumnIndexOrThrow(COL_AMOUNT_AUTO)) == 1,
            batchId = if (isNull(batchIdx)) null else getLong(batchIdx),
            createdAtMillis = getLong(getColumnIndexOrThrow(COL_CREATED_AT))
        )
    }

    private fun InvoiceRecord.toContentValues() = ContentValues().apply {
        put(COL_DATE, DateFormats.toIso(date))
        put(COL_CATEGORY, category.name)
        put(COL_ACCOUNT, account.trim())
        put(COL_REQUEST, requestCode.trim())
        put(COL_AMOUNT, amount)
        put(COL_NOTE, note.trim())
        put(COL_IMAGE_PATH, imagePath)
        put(COL_DATE_AUTO, if (dateAutoDetected) 1 else 0)
        put(COL_AMOUNT_AUTO, if (amountAutoDetected) 1 else 0)
        if (batchId == null) putNull(COL_BATCH_ID) else put(COL_BATCH_ID, batchId)
        put(COL_CREATED_AT, createdAtMillis)
    }

    companion object {
        private const val DB_NAME = "viatiq_invoices.db"
        private const val DB_VERSION = 2

        private const val TABLE_BATCHES = "report_batches"
        private const val COL_B_ID = "id"
        private const val COL_B_TITLE = "title"
        private const val COL_B_CREATED_AT = "created_at"
        private const val COL_B_COUNT = "invoice_count"
        private const val COL_B_TOTAL = "grand_total"
        private const val COL_B_EXCEL_NAME = "excel_file_name"
        private const val COL_B_PDF_NAME = "pdf_file_name"
        private const val COL_B_EXCEL_PATH = "excel_display_path"
        private const val COL_B_PDF_PATH = "pdf_display_path"

        private const val TABLE_INVOICES = "invoices"
        private const val COL_ID = "id"
        private const val COL_DATE = "invoice_date"
        private const val COL_CATEGORY = "category"
        private const val COL_ACCOUNT = "account"
        private const val COL_REQUEST = "request_code"
        private const val COL_AMOUNT = "amount"
        private const val COL_NOTE = "note"
        private const val COL_IMAGE_PATH = "image_path"
        private const val COL_DATE_AUTO = "date_auto"
        private const val COL_AMOUNT_AUTO = "amount_auto"
        private const val COL_BATCH_ID = "batch_id"
        private const val COL_CREATED_AT = "created_at"
    }
}
