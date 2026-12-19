package com.viatiq.app.data

import android.content.Context
import com.viatiq.app.model.ThemeMode

class PreferencesManager(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getThemeMode(): ThemeMode {
        val raw = prefs.getString(KEY_THEME, ThemeMode.SYSTEM.name)
        return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME, mode.name).apply()
    }

    fun getCurrencySymbol(): String = prefs.getString(KEY_CURRENCY, "") ?: ""

    fun setCurrencySymbol(symbol: String) {
        prefs.edit().putString(KEY_CURRENCY, symbol).apply()
    }

    fun getLastCustomAccount(): String = prefs.getString(KEY_LAST_ACCOUNT, "") ?: ""

    fun setLastCustomAccount(account: String) {
        prefs.edit().putString(KEY_LAST_ACCOUNT, account.trim()).apply()
    }

    fun getUseCommaDecimal(): Boolean = prefs.getBoolean(KEY_COMMA_DECIMAL, false)

    fun setUseCommaDecimal(useComma: Boolean) {
        prefs.edit().putBoolean(KEY_COMMA_DECIMAL, useComma).apply()
    }

    companion object {
        private const val PREFS_NAME = "viatiq_prefs"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_CURRENCY = "currency_symbol"
        private const val KEY_LAST_ACCOUNT = "last_custom_account"
        private const val KEY_COMMA_DECIMAL = "use_comma_decimal"
    }
}
