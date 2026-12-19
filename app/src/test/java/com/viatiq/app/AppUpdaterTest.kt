package com.viatiq.app

import com.viatiq.app.pdf.PdfExporter
import com.viatiq.app.update.AppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {

    @Test
    fun sanitizesPdfFileNameProperly() {
        assertEquals("Viatiq_ABBOTT_2026-12-18.pdf", PdfExporter.sanitizeFileName("Viatiq_ABBOTT_2026-12-18.xlsx"))
        assertEquals("Reporte_Dic.pdf", PdfExporter.sanitizeFileName("Reporte:Dic.pdf"))
        assertEquals("Viatiq_Facturas.pdf", PdfExporter.sanitizeFileName("   "))
    }

    @Test
    fun detectsNewerSemanticVersions() {
        assertTrue(AppUpdater.isNewerVersion("1.0.0", "1.0.1"))
        assertTrue(AppUpdater.isNewerVersion("1.0.2", "v1.0.10"))
        assertTrue(AppUpdater.isNewerVersion("1.0.9", "1.1.0"))
        assertTrue(AppUpdater.isNewerVersion("1.0.0-debug", "v1.0.1"))
        assertFalse(AppUpdater.isNewerVersion("1.0.2", "1.0.2"))
        assertFalse(AppUpdater.isNewerVersion("1.0.5", "v1.0.3"))
        assertFalse(AppUpdater.isNewerVersion("2.0.0", "1.9.9"))
        assertFalse(AppUpdater.isNewerVersion("1.0.0", ""))
    }
}
