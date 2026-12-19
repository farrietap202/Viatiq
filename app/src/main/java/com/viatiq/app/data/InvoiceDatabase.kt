package com.viatiq.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.viatiq.app.model.DateFormats
import com.viatiq.app.model.ExpenseCategory
import com.viatiq.app.model.InvoiceRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class InvoiceDatabase(context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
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
                $COL_CREATED_AT INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_invoices_date ON $TABLE_INVOICES($COL_DATE DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Future migrations go here cleanly without losing user data
    }

    suspend fun getAllInvoices(): List<InvoiceRecord> = withContext(Dispatchers.IO) {
        val list = mutableListOf<InvoiceRecord>()
        readableDatabase.query(
            TABLE_INVOICES,
            null,
            null,
            null,
            null,
            null,
            "$COL_DATE DESC, $COL_CREATED_AT DESC"
        ).use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(COL_ID)
            val dateIdx = cursor.getColumnIndexOrThrow(COL_DATE)
            val catIdx = cursor.getColumnIndexOrThrow(COL_CATEGORY)
            val accIdx = cursor.getColumnIndexOrThrow(COL_ACCOUNT)
            val reqIdx = cursor.getColumnIndexOrThrow(COL_REQUEST)
            val amtIdx = cursor.getColumnIndexOrThrow(COL_AMOUNT)
            val noteIdx = cursor.getColumnIndexOrThrow(COL_NOTE)
            val imgIdx = cursor.getColumnIndexOrThrow(COL_IMAGE_PATH)
            val dateAutoIdx = cursor.getColumnIndexOrThrow(COL_DATE_AUTO)
            val amtAutoIdx = cursor.getColumnIndexOrThrow(COL_AMOUNT_AUTO)
            val createdIdx = cursor.getColumnIndexOrThrow(COL_CREATED_AT)

            while (cursor.moveToNext()) {
                list += InvoiceRecord(
                    id = cursor.getLong(idIdx),
                    date = DateFormats.fromIso(cursor.getString(dateIdx)),
                    category = ExpenseCategory.fromNameOrDefault(cursor.getString(catIdx)),
                    account = cursor.getString(accIdx),
                    requestCode = cursor.getString(reqIdx),
                    amount = cursor.getDouble(amtIdx),
                    note = cursor.getString(noteIdx),
                    imagePath = cursor.getString(imgIdx),
                    dateAutoDetected = cursor.getInt(dateAutoIdx) == 1,
                    amountAutoDetected = cursor.getInt(amtAutoIdx) == 1,
                    createdAtMillis = cursor.getLong(createdIdx)
                )
            }
        }
        list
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

    suspend fun deleteAll(): Int = withContext(Dispatchers.IO) {
        writableDatabase.delete(TABLE_INVOICES, null, null)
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
        put(COL_CREATED_AT, createdAtMillis)
    }

    companion object {
        private const val DB_NAME = "viatiq_invoices.db"
        private const val DB_VERSION = 1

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
        private const val COL_CREATED_AT = "created_at"
    }
}
