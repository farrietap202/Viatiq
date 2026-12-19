<div align="center">
  <img src="docs/viatiq-logo.jpg" alt="Viátiq Logo" width="120" style="border-radius: 24px;" />
  <h1>Viátiq</h1>
  <p><strong>Control inteligente de facturas y viáticos en Android</strong></p>
  <p>Captura con cámara nativa sin pérdida de calidad • OCR offline de fecha y monto • Exportación a Excel (.xlsx) con fórmulas reales</p>
</div>

---

## ✨ Características principales

- **Cámara nativa real del celular (sin desenfoque ni pérdida de calidad):** Utiliza `ActivityResultContracts.TakePicture()` + `FileProvider` a resolución completa del sensor, aprovechando el enfoque automático, HDR, estabilización y modo nocturno propios de cada teléfono (Samsung, Pixel, Xiaomi, Motorola, Honor, etc.). Además corrige automáticamente la orientación EXIF.
- **Detección automática OCR (100% offline):** Integrada con Google ML Kit Text Recognition para leer la **fecha** de la factura (y sugerir el **monto total**). Si no se detecta fecha, asigna automáticamente la **fecha del día** y siempre permite editarla manualmente.
- **Categorías completas:** `Desayuno`, `Almuerzo`, `Cena`, `Parqueo` y `Estadía`.
- **Cuenta y Request inteligentes:**
  - `ABBOTT` seleccionada por defecto.
  - Si `Cuenta` es `ABBOTT`, genera automáticamente el Request: **`CR-DDMMMYY-ABBOTT-BF`** (ejemplo: `CR-09ABR26-ABBOTT-BF`), actualizándose en vivo al cambiar la fecha (y editable si alguna factura tiene una excepción).
  - Opción **Manual** para escribir cualquier otro nombre de cuenta y Request libremente.
- **Excel (.xlsx) profesional y fiel al formato:**
  - **Hoja 1 — `Reporte Viáticos`:** Agrupa automáticamente las facturas del mismo día/cuenta/request en una sola fila con columnas `Cuenta | Request | fecha | Desayuno | Almuerzo | Cena | Parqueo | Estadía`, fila `Totales` con fórmulas `=SUM(...)` reales y fila `Total a pagar` resaltada.
  - **Hoja 2 — `Detalle Facturas`:** Registro individual de auditoría con cada factura capturada.
- **Vista previa + Descargar + Compartir + Abrir:** Visualiza la tabla Excel antes de exportar, edita el nombre del archivo, descárgalo en `Descargas/Viatiq/`, compártelo por WhatsApp/Correo/Drive o ábrelo directo en Excel/Google Sheets.
- **Actualizaciones integradas desde la app:** Botón de actualización en la barra superior (y en Ajustes) que consulta automáticamente GitHub Releases, muestra novedades y tamaño, descarga el APK con barra de progreso y abre el instalador nativo sin tener que entrar al navegador.
- **Diseño adaptable + Modo Oscuro y Claro:** Material 3 responsivo para cualquier tamaño de celular o tablet, con selector de tema **Sistema / Claro / Oscuro**.

---

## 📦 Cómo obtener el APK compilado en tu GitHub

Este repositorio incluye un workflow automático en **GitHub Actions** (`.github/workflows/build-apk.yml`) que ejecuta las pruebas unitarias y compila el APK listo para instalar **cada vez que subes cambios a `main`**.

1. Sube esta carpeta a un repositorio nuevo en tu GitHub.
2. GitHub Actions compilará automáticamente **`Viatiq-v1.0.0.apk`** (tarda ~2–4 minutos).
3. Ve a la pestaña **Releases** (o **Actions → Viatiq-APK**) en tu repositorio desde tu celular Android.
4. Descarga **`Viatiq-v1.0.0.apk`** e instálalo.

> **Nota sobre firma de Release (opcional):** Por defecto el workflow firma el APK automáticamente para que sea instalable de inmediato sin configurar nada. Si deseas una llave de firma permanente, agrega estos 4 Secrets en *Settings → Secrets and variables → Actions*: `VIATIQ_KEYSTORE_BASE64`, `VIATIQ_KEYSTORE_PASSWORD`, `VIATIQ_KEY_ALIAS` y `VIATIQ_KEY_PASSWORD`.

---

## 🛠️ Stack técnico

- **Lenguaje:** Kotlin 2.0.21
- **UI:** Jetpack Compose + Material 3 (Edge-to-Edge)
- **OCR Offline:** Google ML Kit Text Recognition v2 (`16.0.1`)
- **Excel (.xlsx):** Generador OpenXML puro en Kotlin (`ZipOutputStream`, sin Apache POI, APK liviano y rápido)
- **Persistencia local:** SQLite nativo (`SQLiteOpenHelper`) + `SharedPreferences`
- **Compatibilidad:** Android 7.0 (`minSdk 24`) hasta Android 15/16 (`targetSdk 35`)
- **CI/CD:** GitHub Actions (JDK 17 + Gradle 8.10.2 + Android SDK 35 + Unit Tests)
