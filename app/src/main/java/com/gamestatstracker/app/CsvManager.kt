package com.gamestatstracker.app

import android.content.Context
import android.util.Base64
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*

object CsvManager {
    private const val FILE_NAME = "game_stats_log.csv"

    fun getCsvFile(context: Context): File {
        val file = File(context.getExternalFilesDir(null), FILE_NAME)
        if (!file.exists()) {
            file.writeText("Timestamp,Game,FPS,Achievement_Or_Event\n")
        }
        return file
    }

    fun logEvent(context: Context, game: String, fps: Int, event: String) {
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val safeGame = game.replace(",", " ")
        val safeEvent = event.replace(",", " ")
        getCsvFile(context).appendText("$time,$safeGame,$fps,$safeEvent\n")
    }

    fun importCsv(context: Context, importedText: String) {
        getCsvFile(context).writeText(importedText)
    }

    fun uploadToGitHub(context: Context, token: String, repoOwner: String, repoName: String): Boolean {
        return try {
            val content = getCsvFile(context).readText()
            val encoded = Base64.encodeToString(content.toByteArray(), Base64.NO_WRAP)
            val url = URL("https://github.com")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/vnd.github+json")
                doOutput = true
            }
            val body = JSONObject().apply {
                put("message", "Update game stats CSV")
                put("content", encoded)
            }
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            conn.responseCode in 200..299
        } catch (e: Exception) {
            false
        }
    }
}
