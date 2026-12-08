package de.neontasks.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.neontasks.data.AppDatabase
import java.io.File
import java.io.FileOutputStream
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Private, authenticated local snapshots. The Android Keystore key never leaves this install. */
object AutomaticBackupManager {
    private const val KEY_ALIAS = "nyxo_local_backup_v1"
    private const val PREFS = "nyxo_backup_settings"
    private const val FILE_PREFIX = "nyxo-backup-"
    private const val MAGIC = "NYXOBK01"

    fun schedule(context: Context, enabled: Boolean) {
        val manager = WorkManager.getInstance(context)
        if (!enabled) {
            manager.cancelUniqueWork("nyxo-periodic-backup")
            return
        }
        val request = PeriodicWorkRequestBuilder<BackupWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(2, TimeUnit.HOURS)
            .build()
        manager.enqueueUniquePeriodicWork("nyxo-periodic-backup", ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun isEnabled(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enabled", true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", enabled).apply()
        schedule(context, enabled)
    }

    fun create(context: Context): File {
        val db = AppDatabase.get(context)
        db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { cursor ->
            if (cursor.moveToFirst()) { /* Consume the checkpoint result before copying the database. */ }
        }
        val source = context.getDatabasePath("neon_tasks.db")
        check(source.exists()) { "Datenbankdatei nicht gefunden" }
        val plain = File(context.cacheDir, "nyxo-backup-tmp.db")
        source.copyTo(plain, overwrite = true)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(plain.readBytes())
        plain.delete()
        val dir = File(context.filesDir, "secure_backups").apply { mkdirs() }
        val output = File(dir, "$FILE_PREFIX${System.currentTimeMillis()}.nyxobak")
        FileOutputStream(output).use { stream ->
            stream.write(MAGIC.toByteArray(Charsets.US_ASCII))
            stream.write(cipher.iv.size)
            stream.write(cipher.iv)
            stream.write(encrypted)
        }
        dir.listFiles()?.filter { it.name.startsWith(FILE_PREFIX) }?.sortedByDescending { it.lastModified() }?.drop(3)?.forEach { it.delete() }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong("last_success", System.currentTimeMillis()).apply()
        DebugLog.write(context, "BACKUP_CREATED", "Verschlüsselte lokale Sicherung erstellt (${output.length()} Bytes)")
        return output
    }

    /** Restores only when the database is absent, never overwriting an existing user database. */
    fun restoreIfDatabaseMissing(context: Context): Boolean {
        val database = context.getDatabasePath("neon_tasks.db")
        if (database.exists()) return false
        val dir = File(context.filesDir, "secure_backups")
        val latest = dir.listFiles()?.filter { it.name.startsWith(FILE_PREFIX) }?.maxByOrNull { it.lastModified() } ?: return false
        val bytes = latest.readBytes()
        val magic = MAGIC.toByteArray(Charsets.US_ASCII)
        require(bytes.size > magic.size + 13 && bytes.copyOfRange(0, magic.size).contentEquals(magic)) { "Ungültige NYXO-Sicherung" }
        val ivLength = bytes[magic.size].toInt() and 0xff
        val ivStart = magic.size + 1
        val iv = bytes.copyOfRange(ivStart, ivStart + ivLength)
        val encrypted = bytes.copyOfRange(ivStart + ivLength, bytes.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        database.parentFile?.mkdirs()
        File(database.absolutePath + "-wal").delete()
        File(database.absolutePath + "-shm").delete()
        FileOutputStream(database).use { it.write(cipher.doFinal(encrypted)) }
        DebugLog.write(context, "BACKUP_RESTORED", "Datenbank aus lokaler NYXO-Sicherung wiederhergestellt")
        return true
    }

    fun lastSuccess(context: Context): Long = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("last_success", 0L)

    private fun getOrCreateKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }
}

class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        if (AutomaticBackupManager.isEnabled(applicationContext)) AutomaticBackupManager.create(applicationContext)
        Result.success()
    } catch (error: Exception) {
        DebugLog.write(applicationContext, "BACKUP_FAILED", "${error.javaClass.simpleName}: ${error.message}")
        Result.retry()
    }
}
