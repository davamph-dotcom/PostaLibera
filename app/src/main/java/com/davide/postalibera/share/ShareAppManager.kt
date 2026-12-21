package com.davide.postalibera.share

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.davide.postalibera.AppState
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Condivisione dell'APK PostaLibera installato su questo telefono.
 *
 * - Copia base + eventuali split dalla directory di installazione in cache,
 *   con nome versione, dimensione e SHA-256 verificati.
 * - Se non ci sono split condivide direttamente l'APK; se ci sono split
 *   condivide tutti gli APK insieme e crea anche un pacchetto ZIP per
 *   Download (gli split vanno installati insieme, mai il solo base).
 * - Il QR locale delle altre app della suite non e' incluso nella v1.
 */
object ShareAppManager {
    data class Part(
        val displayName: String,
        val file: File,
        val size: Long,
        val sha256: String,
        val isBase: Boolean,
    )

    data class Prepared(
        val versionName: String,
        val versionCode: Long,
        val parts: List<Part>,
        /** APK singolo, oppure ZIP base+splits quando esistono split. */
        val packageFile: File,
        val packageMime: String,
        val packageSha256: String,
        val totalApkSize: Long,
    ) {
        val splitCount: Int get() = parts.count { !it.isBase }
        val hasSplits: Boolean get() = splitCount > 0
    }


    fun prepare(ctx: Context): Prepared {
        // Cache ricreata a ogni preparazione: nomi e hash sempre freschi.
        // proprio quel file (rientrare in Aspetto non deve interromperlo).
        val pm = ctx.packageManager
        val appInfo = pm.getApplicationInfo(ctx.packageName, 0)
        val pkgInfo = pm.getPackageInfo(ctx.packageName, 0)
        val versionName = pkgInfo.versionName ?: "sconosciuta"
        val versionCode = if (Build.VERSION.SDK_INT >= 28) pkgInfo.longVersionCode
            else @Suppress("DEPRECATION") pkgInfo.versionCode.toLong()
        val safeVersion = versionName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val dir = File(ctx.cacheDir, "share-app/v$safeVersion").apply {
            deleteRecursively(); mkdirs()
        }
        val sources = buildList {
            add(File(appInfo.sourceDir) to true)
            appInfo.splitSourceDirs?.forEach { add(File(it) to false) }
        }.distinctBy { it.first.absolutePath }
        require(sources.isNotEmpty() && sources.first().first.isFile) {
            "APK installato non trovato"
        }
        val parts = sources.mapIndexed { index, (source, isBase) ->
            require(source.isFile && source.length() > 0) { "File APK mancante: ${source.name}" }
            val name = when {
                isBase && sources.size == 1 -> "PostaLibera-v$safeVersion.apk"
                isBase -> "PostaLibera-v$safeVersion-base.apk"
                else -> "PostaLibera-v$safeVersion-split-${index}-" +
                    source.name.replace(Regex("[^A-Za-z0-9._-]"), "_")
                        .removeSuffix(".apk") + ".apk"
            }
            val dest = File(dir, name)
            source.inputStream().use { input ->
                dest.outputStream().use { output -> input.copyTo(output, 256 * 1024) }
            }
            require(dest.length() == source.length()) {
                "Copia incompleta di ${source.name}: ${dest.length()} su ${source.length()} byte"
            }
            Part(name, dest, dest.length(), sha256(dest), isBase)
        }
        val packageFile: File
        val packageMime: String
        if (parts.size == 1) {
            packageFile = parts.first().file
            packageMime = "application/vnd.android.package-archive"
        } else {
            packageFile = File(dir, "PostaLibera-v$safeVersion-base-e-split.zip")
            ZipOutputStream(BufferedOutputStream(FileOutputStream(packageFile))).use { zip ->
                parts.forEach { part ->
                    zip.putNextEntry(ZipEntry(part.displayName))
                    FileInputStream(part.file).use { it.copyTo(zip, 256 * 1024) }
                    zip.closeEntry()
                }
                val readme = buildString {
                    appendLine("PostaLibera v$versionName (versionCode $versionCode)")
                    appendLine()
                    appendLine("Questo pacchetto contiene APK base + split: vanno installati INSIEME.")
                    appendLine("Non installare il solo file base: potrebbe mancare una parte dell'app.")
                    appendLine("Usa un installer che supporta split/APKS, oppure installa con adb:")
                    appendLine("adb install-multiple " + parts.joinToString(" ") { it.displayName })
                    appendLine()
                    appendLine("Requisiti: Android 8.0+.")
                    appendLine("Al primo avvio non ci sono orari: importa il tuo foglio turni. I testi LRCLIB richiedono internet solo su richiesta; il resto funziona offline e in rete locale.")
                    appendLine("Sul telefono: consenti l'installazione da questa origine")
                    appendLine("(Impostazioni > App > Accesso speciale > Installa app sconosciute),")
                    appendLine("poi apri il pacchetto e conferma. Play Protect puo' chiedere conferma.")
                }
                zip.putNextEntry(ZipEntry("LEGGIMI-installazione.txt"))
                zip.write(readme.toByteArray(Charsets.UTF_8)); zip.closeEntry()
                val sums = parts.joinToString("\n") { "${it.sha256}  ${it.displayName}" } + "\n"
                zip.putNextEntry(ZipEntry("SHA256SUMS.txt"))
                zip.write(sums.toByteArray(Charsets.UTF_8)); zip.closeEntry()
            }
            packageMime = "application/zip"
        }
        val prepared = Prepared(
            versionName = versionName,
            versionCode = versionCode,
            parts = parts,
            packageFile = packageFile,
            packageMime = packageMime,
            packageSha256 = sha256(packageFile),
            totalApkSize = parts.sumOf { it.size },
        )
        AppState.addLog("CondividiApp: " + "Preparato PostaLibera v$versionName vc$versionCode: base+${prepared.splitCount} split, " +
                "${formatSize(prepared.totalApkSize)}, pacchetto ${packageFile.name} " +
                "${formatSize(packageFile.length())}, SHA-256 ${prepared.packageSha256}",
        )
        return prepared
    }

    fun shareChooserIntent(ctx: Context, prepared: Prepared): Intent {
        val authority = "${ctx.packageName}.fileprovider"
        val uris = prepared.parts.map { FileProvider.getUriForFile(ctx, authority, it.file) }
        val text = buildString {
            append("PostaLibera v${prepared.versionName} (APK")
            if (prepared.hasSplits) append(" base + ${prepared.splitCount} split: installali insieme")
            append(") · ${formatSize(prepared.totalApkSize)}")
            append("\nSHA-256 pacchetto: ${prepared.packageSha256}")
            append("\nRequisiti: Android 8.0+. Al primo avvio non ci sono orari: importa il tuo foglio turni.")
            append("\nSul telefono ricevente consenti l'installazione da questa origine, poi apri l'APK.")
        }
        val send = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.android.package-archive"
                putExtra(Intent.EXTRA_STREAM, uris.first())
                clipData = ClipData.newUri(ctx.contentResolver, prepared.parts.first().displayName, uris.first())
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "application/vnd.android.package-archive"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                clipData = ClipData.newUri(ctx.contentResolver, prepared.parts.first().displayName, uris.first()).apply {
                    uris.drop(1).forEach { addItem(ClipData.Item(it)) }
                }
            }
        }.apply {
            putExtra(Intent.EXTRA_SUBJECT, "PostaLibera v${prepared.versionName}")
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "Condividi PostaLibera").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /** Salva in Download/PostaLibera. Su Android 9- serve WRITE_EXTERNAL_STORAGE. */
    fun saveToDownloads(ctx: Context, prepared: Prepared): String {
        val file = prepared.packageFile
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                put(MediaStore.Downloads.MIME_TYPE, prepared.packageMime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/PostaLibera")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Impossibile creare il file in Download")
            try {
                ctx.contentResolver.openOutputStream(uri)?.use { output ->
                    FileInputStream(file).use { it.copyTo(output, 256 * 1024) }
                } ?: error("Impossibile scrivere in Download")
                values.clear(); values.put(MediaStore.Downloads.IS_PENDING, 0)
                ctx.contentResolver.update(uri, values, null, null)
            } catch (e: Exception) {
                runCatching { ctx.contentResolver.delete(uri, null, null) }
                throw e
            }
            AppState.addLog("CondividiApp: " + "Salvato in Download/PostaLibera/${file.name}")
            return "Download/PostaLibera/${file.name}"
        }
        @Suppress("DEPRECATION")
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "PostaLibera",
        ).apply { mkdirs() }
        val dest = File(dir, file.name)
        FileInputStream(file).use { input ->
            FileOutputStream(dest).use { output -> input.copyTo(output, 256 * 1024) }
        }
        require(dest.length() == file.length()) { "Salvataggio incompleto in Download" }
        AppState.addLog("CondividiApp: " + "Salvato in Download/PostaLibera/${file.name}")
        return "Download/PostaLibera/${file.name}"
    }

    fun formatSize(size: Long): String = when {
        size >= 1_000_000_000 -> "%.1f GB".format(Locale.ITALY, size / 1e9)
        size >= 1_000_000 -> "%.1f MB".format(Locale.ITALY, size / 1e6)
        size >= 1_000 -> "%.1f KB".format(Locale.ITALY, size / 1e3)
        else -> "$size B"
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(Locale.US, it) }
    }

}
