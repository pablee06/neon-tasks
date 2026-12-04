package de.neontasks.update

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import de.neontasks.BuildConfig
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class NyxoReleaseInfo(
    val versionName: String,
    val downloadUrl: String,
    val releaseNotes: String
)

object NyxoUpdateManager {
    private const val PREFS = "nyxo_update_settings"
    private const val KEY_DOWNLOAD_ID = "download_id"
    private const val KEY_DOWNLOAD_VERSION = "download_version"
    private const val RELEASE_API = "https://api.github.com/repos/pablee06/neon-tasks/releases/latest"

    fun checkForUpdate(): NyxoReleaseInfo? {
        val connection = (URL(RELEASE_API).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 12_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "NYXO-Android/${BuildConfig.VERSION_NAME}")
        }
        try {
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) {
                throw IllegalStateException("GitHub antwortet mit HTTP $responseCode")
            }
            val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            if (json.optBoolean("draft", false) || json.optBoolean("prerelease", false)) return null

            val remoteVersion = json.optString("tag_name", "").removePrefix("v").trim()
            if (remoteVersion.isBlank()) {
                throw IllegalStateException("Die Release-Version fehlt auf GitHub.")
            }
            if (compareVersions(remoteVersion, BuildConfig.VERSION_NAME) <= 0) return null

            val assets = json.optJSONArray("assets")
                ?: throw IllegalStateException("Das GitHub-Release enthält keine APK-Datei.")
            var apkUrl: String? = null
            for (index in 0 until assets.length()) {
                val asset = assets.optJSONObject(index) ?: continue
                val name = asset.optString("name", "")
                val candidate = asset.optString("browser_download_url", "")
                if (name.endsWith(".apk", ignoreCase = true) && candidate.startsWith("https://")) {
                    apkUrl = candidate
                    break
                }
            }
            return NyxoReleaseInfo(
                versionName = remoteVersion,
                downloadUrl = apkUrl ?: throw IllegalStateException("Im neuesten GitHub-Release wurde keine APK gefunden."),
                releaseNotes = json.optString("body", "").trim()
            )
        } finally {
            connection.disconnect()
        }
    }

    fun downloadUpdate(context: Context, release: NyxoReleaseInfo): Long {
        require(release.downloadUrl.startsWith("https://")) { "Ungültige Download-Adresse." }
        val request = DownloadManager.Request(Uri.parse(release.downloadUrl))
            .setTitle("NYXO ${release.versionName}")
            .setDescription("NYXO-Update wird heruntergeladen")
            .setMimeType("application/vnd.android.package-archive")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(
                context,
                Environment.DIRECTORY_DOWNLOADS,
                "NYXO-${release.versionName}.apk"
            )

        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val id = manager.enqueue(request)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_DOWNLOAD_ID, id)
            .putString(KEY_DOWNLOAD_VERSION, release.versionName)
            .apply()
        return id
    }

    fun savedDownloadVersion(context: Context): String? {
        val version = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_DOWNLOAD_VERSION, null) ?: return null
        return version.takeIf { compareVersions(it, BuildConfig.VERSION_NAME) > 0 }
    }

    fun installDownloadedUpdate(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val downloadId = prefs.getLong(KEY_DOWNLOAD_ID, -1L)
        if (downloadId < 0L) return "Es wurde noch kein Update heruntergeladen."

        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val cursor = manager.query(DownloadManager.Query().setFilterById(downloadId))
        val status = try {
            if (cursor == null || !cursor.moveToFirst()) {
                return "Der Download wurde nicht gefunden. Bitte lade das Update erneut herunter."
            }
            cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
        } finally {
            cursor?.close()
        }

        if (status != DownloadManager.STATUS_SUCCESSFUL) {
            return when (status) {
                DownloadManager.STATUS_FAILED ->
                    "Der Download ist fehlgeschlagen. Suche erneut nach Updates und lade die APK noch einmal herunter."
                DownloadManager.STATUS_PAUSED ->
                    "Der Download ist pausiert. Prüfe deine Internetverbindung."
                else ->
                    "Der Download läuft noch. Warte auf die Download-Benachrichtigung und versuche es danach erneut."
            }
        }

        val apkUri = manager.getUriForDownloadedFile(downloadId)
            ?: return "Die heruntergeladene APK konnte nicht geöffnet werden."

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(settingsIntent)
            return "Erlaube NYXO in den Android-Einstellungen das Installieren unbekannter Apps. Kehre danach zurück und tippe erneut auf Installieren."
        }

        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(installIntent)
        return null
    }

    private fun compareVersions(left: String, right: String): Int {
        val leftParts = left.split('.').map { it.toIntOrNull() ?: 0 }
        val rightParts = right.split('.').map { it.toIntOrNull() ?: 0 }
        for (index in 0 until maxOf(leftParts.size, rightParts.size)) {
            val leftPart = leftParts.getOrElse(index) { 0 }
            val rightPart = rightParts.getOrElse(index) { 0 }
            if (leftPart != rightPart) return leftPart.compareTo(rightPart)
        }
        return 0
    }
}
