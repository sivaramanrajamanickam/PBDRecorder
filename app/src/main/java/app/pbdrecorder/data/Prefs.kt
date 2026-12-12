package app.pbdrecorder.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private fun bool(key: String, def: Boolean) = MutableStateFlow(sp.getBoolean(key, def))
    private fun str(key: String) = MutableStateFlow(sp.getString(key, null))

    private val _showDate = bool("showDate", false)
    private val _showNotes = bool("showNotes", false)
    private val _autoSync = bool("autoSync", true)
    private val _hideSheetCols = bool("hideSheetCols", true)
    private val _account = str("account")
    private val _spreadsheetId = str("spreadsheetId")

    val showDate: StateFlow<Boolean> = _showDate
    val showNotes: StateFlow<Boolean> = _showNotes
    val autoSync: StateFlow<Boolean> = _autoSync
    val hideSheetCols: StateFlow<Boolean> = _hideSheetCols
    val account: StateFlow<String?> = _account
    val spreadsheetId: StateFlow<String?> = _spreadsheetId

    fun setShowDate(v: Boolean) { _showDate.value = v; sp.edit().putBoolean("showDate", v).apply() }
    fun setShowNotes(v: Boolean) { _showNotes.value = v; sp.edit().putBoolean("showNotes", v).apply() }
    fun setAutoSync(v: Boolean) { _autoSync.value = v; sp.edit().putBoolean("autoSync", v).apply() }
    fun setHideSheetCols(v: Boolean) { _hideSheetCols.value = v; sp.edit().putBoolean("hideSheetCols", v).apply() }
    fun setAccount(v: String?) { _account.value = v; sp.edit().putString("account", v).apply() }
    fun setSpreadsheetId(v: String?) { _spreadsheetId.value = v; sp.edit().putString("spreadsheetId", v).apply() }

    /** Saved so the app can show "Signed in" even before the email is known. */
    var signedIn: Boolean
        get() = sp.getBoolean("signedIn", false)
        set(v) { sp.edit().putBoolean("signedIn", v).apply() }

    var lastSyncAt: Long
        get() = sp.getLong("lastSyncAt", 0)
        set(v) { sp.edit().putLong("lastSyncAt", v).apply() }

    /** Recently used learning standards, newest first (for quick chips). */
    fun recentStandards(): List<String> =
        sp.getString("recentStd", "")!!.split('|').filter { it.isNotBlank() }

    fun pushRecentStandard(s: String) {
        val list = (listOf(s) + recentStandards().filter { it != s }).take(12)
        sp.edit().putString("recentStd", list.joinToString("|")).apply()
    }
}
