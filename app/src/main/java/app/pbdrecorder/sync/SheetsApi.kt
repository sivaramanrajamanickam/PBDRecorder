package app.pbdrecorder.sync

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class ApiException(val code: Int, message: String) : IOException(message)

data class SheetInfo(val gid: Int, val title: String)

/** Tiny Google Sheets REST client (no big Google libraries, keeps the APK light). */
class SheetsApi(private val token: String) {
    private val base = "https://sheets.googleapis.com/v4/spreadsheets"

    private fun call(method: String, url: String, body: JSONObject? = null): JSONObject {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 20_000
            conn.readTimeout = 60_000
            conn.setRequestProperty("Authorization", "Bearer $token")
            conn.setRequestProperty("Accept", "application/json")
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val msg = runCatching { JSONObject(text).getJSONObject("error").getString("message") }
                    .getOrDefault(text.take(300))
                throw ApiException(code, "Google Sheets error $code: $msg")
            }
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    /** Creates a spreadsheet with one "History" tab. Returns its id. */
    fun create(title: String, historyGid: Int): String {
        val body = JSONObject()
            .put("properties", JSONObject().put("title", title).put("locale", "en_GB"))
            .put("sheets", JSONArray().put(JSONObject().put("properties",
                JSONObject().put("sheetId", historyGid).put("title", SyncManager.HISTORY_TITLE))))
        return call("POST", base, body).getString("spreadsheetId")
    }

    fun sheets(spreadsheetId: String): List<SheetInfo> {
        val res = call("GET", "$base/$spreadsheetId?fields=sheets.properties(sheetId,title)")
        val arr = res.optJSONArray("sheets") ?: return emptyList()
        return (0 until arr.length()).map {
            val p = arr.getJSONObject(it).getJSONObject("properties")
            SheetInfo(p.getInt("sheetId"), p.getString("title"))
        }
    }

    fun batchUpdate(spreadsheetId: String, requests: JSONArray): JSONObject =
        call("POST", "$base/$spreadsheetId:batchUpdate", JSONObject().put("requests", requests))

    /** The signed-in account's email (needs the "email" scope). */
    fun email(): String? = runCatching {
        call("GET", "https://www.googleapis.com/oauth2/v3/userinfo").optString("email").ifBlank { null }
    }.getOrNull()
}
