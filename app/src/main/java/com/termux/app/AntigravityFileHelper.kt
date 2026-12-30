package com.termux.app

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Base64InputStream
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.URLDecoder
import java.util.Locale

object AntigravityFileHelper {
    private const val MAX_BASE64_DECODED_BYTES = 25L * 1024L * 1024L // 25 MB safety cap
    private val GENERIC_MIME_TYPES = setOf(
        "application/octet-stream",
        "application/binary",
        "binary/octet-stream"
    )
    private val EXT_TO_MIME = mapOf(
        "txt" to "text/plain",
        "log" to "text/plain",
        "md" to "text/markdown",
        "markdown" to "text/markdown",
        "json" to "application/json",
        "jsonl" to "application/json",
        "csv" to "text/csv",
        "tsv" to "text/tab-separated-values",
        "html" to "text/html",
        "htm" to "text/html",
        "css" to "text/css",
        "js" to "application/javascript",
        "mjs" to "application/javascript",
        "ts" to "text/typescript",
        "tsx" to "text/typescript",
        "xml" to "application/xml",
        "yaml" to "text/yaml",
        "yml" to "text/yaml",
        "pdf" to "application/pdf",
        "png" to "image/png",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "webp" to "image/webp",
        "gif" to "image/gif",
        "svg" to "image/svg+xml",
        "zip" to "application/zip",
        "gz" to "application/gzip",
        "zst" to "application/zstd",
        "tar" to "application/x-tar",
        "mp3" to "audio/mpeg",
        "wav" to "audio/wav",
        "webm" to "video/webm",
        "mp4" to "video/mp4",
        "apk" to "application/vnd.android.package-archive"
    )
    private val MIME_TO_EXT = mapOf(
        "text/plain" to "txt",
        "text/markdown" to "md",
        "text/x-markdown" to "md",
        "application/json" to "json",
        "text/json" to "json",
        "text/csv" to "csv",
        "text/tab-separated-values" to "tsv",
        "text/html" to "html",
        "text/css" to "css",
        "application/javascript" to "js",
        "text/javascript" to "js",
        "application/x-javascript" to "js",
        "text/typescript" to "ts",
        "application/xml" to "xml",
        "text/xml" to "xml",
        "text/yaml" to "yaml",
        "application/x-yaml" to "yaml",
        "application/pdf" to "pdf",
        "image/png" to "png",
        "image/jpeg" to "jpg",
        "image/jpg" to "jpg",
        "image/webp" to "webp",
        "image/gif" to "gif",
        "image/svg+xml" to "svg",
        "application/zip" to "zip",
        "application/x-zip-compressed" to "zip",
        "application/gzip" to "gz",
        "application/x-gzip" to "gz",
        "application/zstd" to "zst",
        "application/x-zstd" to "zst",
        "application/x-tar" to "tar",
        "audio/mpeg" to "mp3",
        "audio/wav" to "wav",
        "audio/webm" to "webm",
        "video/webm" to "webm",
        "video/mp4" to "mp4",
        "application/vnd.android.package-archive" to "apk"
    )
    private val RFC5987_FILENAME_REGEX = Regex(
        """(?i)(?:^|;)\s*filename\*\s*=\s*([^';\s]+)'[^']*'([^;\r\n]+)"""
    )
    private val QUOTED_FILENAME_REGEX = Regex(
        """(?i)(?:^|;)\s*filename\s*=\s*"((?:\\.|[^"\\])*)""""
    )
    private val UNQUOTED_FILENAME_REGEX = Regex(
        """(?i)(?:^|;)\s*filename\s*=\s*([^;\r\n"]+)"""
    )

    fun hasPublicDownloadsWriteAccess(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun getDownloadsDir(): File {
        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getShareInboxDir(): File {
        val dir = File(getDownloadsDir(), "AntigravityInbox")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getInternalInboxDir(): File {
        val dir = File(AntigravityEngine.HOME_DIR, "inbox")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /**
     * Strips path separators, parent-traversal segments, control characters, and unsafe symbols
     * while preserving Persian/Arabic/Unicode letters and digits.
     */
    fun sanitizeFileName(rawName: String?, fallbackPrefix: String = "download"): String {
        val base = rawName.orEmpty()
            .replace(Regex("[\\u0000-\\u001F\\u007F]"), "")
            .replace('\\', '/')
            .substringAfterLast('/')
            .trim()
            .replace(Regex("[^\\p{L}\\p{N}._-]"), "_")
            .replace(Regex("\\.{2,}"), "_")
            .trimStart('.')
        return if (base.isBlank()) "${fallbackPrefix}_${System.currentTimeMillis()}" else base.take(120)
    }

    /**
     * Parses filename from an HTTP Content-Disposition header, preferring RFC 5987
     * `filename*=UTF-8''...` over legacy `filename="..."` / `filename=...`.
     */
    fun parseContentDispositionFilename(contentDisposition: String?): String? {
        if (contentDisposition.isNullOrBlank()) return null
        val rfc5987 = RFC5987_FILENAME_REGEX.find(contentDisposition)
        if (rfc5987 != null) {
            val charsetName = rfc5987.groupValues[1].trim().ifBlank { "UTF-8" }
            val rawEncoded = rfc5987.groupValues[2].trim().trim('"')
            val decoded = runCatching {
                val safePlus = rawEncoded.replace("+", "%2B")
                URLDecoder.decode(safePlus, charsetName)
            }.getOrElse {
                runCatching { URLDecoder.decode(rawEncoded.replace("+", "%2B"), "UTF-8") }.getOrNull()
            }
            if (!decoded.isNullOrBlank()) return decoded.trim()
        }
        val quoted = QUOTED_FILENAME_REGEX.find(contentDisposition)
        if (quoted != null) {
            val unescaped = quoted.groupValues[1].replace(Regex("""\\(.)"""), "$1").trim()
            if (unescaped.isNotBlank()) return unescaped
        }
        val unquoted = UNQUOTED_FILENAME_REGEX.find(contentDisposition)
        if (unquoted != null) {
            val value = unquoted.groupValues[1].trim()
            if (value.isNotBlank()) return value
        }
        return null
    }

    fun inferExtensionFromMime(mimeType: String?): String? {
        val clean = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
        if (clean.isEmpty() || clean in GENERIC_MIME_TYPES) return null
        MIME_TO_EXT[clean]?.let { return it }
        return runCatching {
            MimeTypeMap.getSingleton().getExtensionFromMimeType(clean)
        }.getOrNull()?.takeIf { it.isNotBlank() && !it.equals("bin", ignoreCase = true) }
    }

    fun inferMimeType(fileName: String?, providedMime: String? = null): String? {
        val cleanProvided = providedMime?.substringBefore(';')?.trim()?.lowercase(Locale.US)
            ?.takeIf { it.isNotBlank() }
        val ext = fileName?.substringAfterLast('.', "")?.trim()?.lowercase(Locale.US)
            ?.takeIf { it.isNotEmpty() && it != fileName.lowercase(Locale.US) }
        val fromExt = if (ext != null) {
            EXT_TO_MIME[ext] ?: runCatching {
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            }.getOrNull()?.takeIf { it.isNotBlank() }
        } else null
        return when {
            cleanProvided != null && cleanProvided !in GENERIC_MIME_TYPES -> cleanProvided
            fromExt != null -> fromExt
            else -> cleanProvided
        }
    }

    fun inferFromMagicBytes(headerBytes: ByteArray?): Pair<String, String>? {
        if (headerBytes == null || headerBytes.isEmpty()) return null
        fun startsWithBytes(vararg bytes: Int): Boolean {
            if (headerBytes.size < bytes.size) return false
            for (i in bytes.indices) {
                if ((headerBytes[i].toInt() and 0xFF) != bytes[i]) return false
            }
            return true
        }
        if (startsWithBytes(0x25, 0x50, 0x44, 0x46, 0x2D)) return "pdf" to "application/pdf"
        if (startsWithBytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) return "png" to "image/png"
        if (startsWithBytes(0xFF, 0xD8, 0xFF)) return "jpg" to "image/jpeg"
        if (startsWithBytes(0x47, 0x49, 0x46, 0x38, 0x37, 0x61) ||
            startsWithBytes(0x47, 0x49, 0x46, 0x38, 0x39, 0x61)
        ) return "gif" to "image/gif"
        if (headerBytes.size >= 12 &&
            startsWithBytes(0x52, 0x49, 0x46, 0x46) &&
            headerBytes[8].toInt() == 0x57 && headerBytes[9].toInt() == 0x45 &&
            headerBytes[10].toInt() == 0x42 && headerBytes[11].toInt() == 0x50
        ) return "webp" to "image/webp"
        if (startsWithBytes(0x50, 0x4B, 0x03, 0x04)) return "zip" to "application/zip"
        if (startsWithBytes(0x28, 0xB5, 0x2F, 0xFD)) return "zst" to "application/zstd"
        if (startsWithBytes(0x1F, 0x8B)) return "gz" to "application/gzip"

        val headText = String(headerBytes, 0, headerBytes.size.coerceAtMost(256), Charsets.UTF_8)
            .trimStart('\uFEFF', ' ', '\t', '\r', '\n')
            .lowercase(Locale.US)
        if (headText.startsWith("<svg") || (headText.startsWith("<?xml") && headText.contains("<svg"))) {
            return "svg" to "image/svg+xml"
        }
        if (headText.startsWith("<!doctype html") || headText.startsWith("<html")) {
            return "html" to "text/html"
        }
        return null
    }

    /**
     * Resolves a clean, safe filename and MIME type, repairing missing or spurious `.bin`
     * extensions using Content-Disposition (including RFC 5987), MIME type, and magic bytes.
     */
    fun resolveDownloadFilenameAndMime(
        rawName: String?,
        contentDisposition: String?,
        mimeType: String?,
        headerBytes: ByteArray? = null
    ): Pair<String, String?> {
        val cdName = parseContentDispositionFilename(contentDisposition)
        val rawTrimmed = rawName?.trim()?.takeIf { it.isNotBlank() }
        val explicitCdBin = cdName?.lowercase(Locale.US)?.endsWith(".bin") == true
        var candidate = cdName?.takeIf { it.isNotBlank() } ?: rawTrimmed

        val magic = inferFromMagicBytes(headerBytes)
        val mimeExt = inferExtensionFromMime(mimeType)
        val betterExt = mimeExt ?: magic?.first

        if (candidate == null) {
            candidate = if (betterExt != null) "download.$betterExt" else "download_${System.currentTimeMillis()}"
        } else if (!explicitCdBin) {
            val lower = candidate.lowercase(Locale.US)
            val hasDot = candidate.contains('.') && !candidate.endsWith('.')
            if (lower.endsWith(".bin") && betterExt != null && !betterExt.equals("bin", ignoreCase = true)) {
                candidate = candidate.dropLast(4) + ".$betterExt"
            } else if (!hasDot && betterExt != null) {
                candidate = "$candidate.$betterExt"
            }
        }

        val safeName = sanitizeFileName(candidate, "download")
        val resolvedMime = inferMimeType(safeName, mimeType) ?: magic?.second
        return safeName to resolvedMime
    }

    internal fun resolveMediaStoreMime(safeName: String, resolvedMime: String?): String? {
        val ext = safeName.substringAfterLast('.', "").lowercase(Locale.US)
            .takeIf { it.isNotEmpty() && it != safeName.lowercase(Locale.US) }
        if (ext != null) {
            val systemMime = runCatching {
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            }.getOrNull()?.takeIf { it.isNotBlank() }
            if (systemMime != null) return systemMime

            val clean = resolvedMime?.substringBefore(';')?.trim()?.lowercase(Locale.US)
                ?.takeIf { it.isNotBlank() && it !in GENERIC_MIME_TYPES }
            if (clean != null) {
                val mappedExt = runCatching {
                    MimeTypeMap.getSingleton().getExtensionFromMimeType(clean)
                }.getOrNull()
                if (mappedExt == null || mappedExt.equals(ext, ignoreCase = true)) {
                    return clean
                }
            }
            // Do not force application/octet-stream when a non-standard extension is known,
            // otherwise MediaProvider appends `.bin` to DISPLAY_NAME.
            return null
        }
        return resolvedMime?.substringBefore(';')?.trim()?.ifBlank { null } ?: "application/octet-stream"
    }

    /**
     * Returns a non-colliding File inside [dir] without overwriting existing files.
     */
    fun uniqueFile(dir: File, safeName: String): File {
        if (!dir.exists()) dir.mkdirs()
        var candidate = File(dir, safeName)
        if (!candidate.exists()) return candidate

        val dotIdx = if (safeName.endsWith(".tar.zst", ignoreCase = true)) {
            safeName.length - ".tar.zst".length
        } else safeName.lastIndexOf('.')
        val stem = if (dotIdx > 0) safeName.substring(0, dotIdx) else safeName
        val ext = if (dotIdx > 0) safeName.substring(dotIdx) else ""
        var counter = 1
        while (candidate.exists() && counter < 10_000) {
            candidate = File(dir, "$stem ($counter)$ext")
            counter++
        }
        return candidate
    }

    fun isLocalhostUri(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host?.lowercase() ?: return false
        return host == "localhost" || host == "127.0.0.1"
    }

    fun isTrustedHubUri(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host?.lowercase() ?: return false
        if ((host == "localhost" || host == "127.0.0.1") &&
            (uri.port == AntigravityEngine.HUB_PORT || uri.port == AntigravityCustomApiStore.BRIDGE_PORT)
        ) {
            return true
        }
        val customOrigin = AntigravityEngine.activeCustomHubOrigin ?: return false
        val candidateOrigin = AntigravityEngine.extractOrigin(url) ?: return false
        return candidateOrigin.equals(customOrigin, ignoreCase = true)
    }

    /**
     * Streams Base64 decoding directly to disk in 64 KB chunks with a 25 MB cap
     * so large blob:/data: downloads never OOM and never overwrite existing files.
     */
    fun saveBase64ToDownloads(rawFilename: String?, base64Data: String): Result<File> {
        return try {
            val dataUriMime = extractDataUriMime(base64Data)
            val cleanB64 = base64Data.substringAfter("base64,", base64Data).trim()
            val estimatedBytes = (cleanB64.length.toLong() * 3L) / 4L
            if (estimatedBytes > MAX_BASE64_DECODED_BYTES) {
                return Result.failure(IllegalArgumentException("Download exceeds 25 MB limit"))
            }
            val headerBytes = decodeBase64HeaderBytes(cleanB64)
            val (safeName, _) = resolveDownloadFilenameAndMime(rawFilename, null, dataUriMime, headerBytes)
            val outFile = uniqueFile(getDownloadsDir(), safeName)
            FileOutputStream(outFile).use { dst ->
                decodeBase64Stream(cleanB64, dst)
            }
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Context-aware download saver that falls back to MediaStore.Downloads (Android 10+)
     * or app-external Downloads when All Files Access was not granted.
     */
    fun saveBase64ToDownloads(
        context: Context,
        rawFilename: String?,
        base64Data: String,
        mimeType: String? = null
    ): Result<String> {
        val dataUriMime = extractDataUriMime(base64Data)
        val effectiveMime = mimeType?.takeIf { it.isNotBlank() && it.lowercase(Locale.US) !in GENERIC_MIME_TYPES }
            ?: dataUriMime
        val cleanB64 = base64Data.substringAfter("base64,", base64Data).trim()
        val estimatedBytes = (cleanB64.length.toLong() * 3L) / 4L
        if (estimatedBytes > MAX_BASE64_DECODED_BYTES) {
            return Result.failure(IllegalArgumentException("Download exceeds 25 MB limit"))
        }
        val headerBytes = decodeBase64HeaderBytes(cleanB64)
        return saveToDownloadsWithFallback(context, rawFilename, effectiveMime, headerBytes) { dst ->
            decodeBase64Stream(cleanB64, dst)
        }
    }

    @JvmOverloads
    fun saveToDownloadsWithFallback(
        context: Context,
        rawFilename: String?,
        mimeType: String? = null,
        headerBytes: ByteArray? = null,
        writer: (OutputStream) -> Unit
    ): Result<String> {
        val (safeName, resolvedMime) = resolveDownloadFilenameAndMime(rawFilename, null, mimeType, headerBytes)
        if (hasPublicDownloadsWriteAccess(context)) {
            return runCatching {
                val outFile = uniqueFile(getDownloadsDir(), safeName)
                try {
                    FileOutputStream(outFile).use(writer)
                } catch (e: Exception) {
                    runCatching { outFile.delete() }
                    throw e
                }
                runCatching {
                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(outFile.absolutePath),
                        resolvedMime?.let { arrayOf(it) },
                        null
                    )
                }
                "Download/${outFile.name}"
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            var insertedUri: Uri? = null
            return try {
                val resolver = context.contentResolver
                val mediaStoreMime = resolveMediaStoreMime(safeName, resolvedMime)
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    if (mediaStoreMime != null) {
                        put(MediaStore.Downloads.MIME_TYPE, mediaStoreMime)
                    }
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return Result.failure(IllegalStateException("Unable to create entry in Downloads"))
                insertedUri = uri
                resolver.openOutputStream(uri)?.use(writer)
                    ?: return Result.failure(IllegalStateException("Unable to open Downloads output stream"))
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                val actualName = resolver.query(
                    uri,
                    arrayOf(MediaStore.Downloads.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { c ->
                    if (c.moveToFirst()) c.getString(0)?.ifBlank { null } else null
                } ?: safeName
                Result.success("Download/$actualName")
            } catch (e: Exception) {
                insertedUri?.let { runCatching { context.contentResolver.delete(it, null, null) } }
                Result.failure(e)
            }
        }
        return runCatching {
            val fallbackDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: File(context.filesDir, "downloads").apply { mkdirs() }
            val outFile = uniqueFile(fallbackDir, safeName)
            try {
                FileOutputStream(outFile).use(writer)
            } catch (e: Exception) {
                runCatching { outFile.delete() }
                throw e
            }
            outFile.absolutePath
        }
    }

    private fun extractDataUriMime(dataUrl: String): String? {
        if (!dataUrl.startsWith("data:", ignoreCase = true)) return null
        val header = dataUrl.substring(5).substringBefore(',', "")
        val mime = header.substringBefore(';').trim().lowercase(Locale.US)
        return mime.takeIf { it.isNotEmpty() && it.contains('/') }
    }

    private fun decodeBase64HeaderBytes(cleanB64: String): ByteArray? {
        if (cleanB64.isEmpty()) return null
        val sample = cleanB64.take(256).filterNot { it.isWhitespace() }
        val alignedLen = (sample.length / 4) * 4
        if (alignedLen < 4) return null
        return runCatching {
            Base64.decode(sample.substring(0, alignedLen), Base64.DEFAULT)
        }.getOrNull()
    }

    private fun decodeBase64Stream(cleanB64: String, dst: OutputStream) {
        val b64Stream = Base64InputStream(
            ByteArrayInputStream(cleanB64.toByteArray(Charsets.US_ASCII)),
            Base64.DEFAULT
        )
        var totalWritten = 0L
        b64Stream.use { src ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = src.read(buf)
                if (n <= 0) break
                totalWritten += n
                if (totalWritten > MAX_BASE64_DECODED_BYTES) {
                    throw IllegalArgumentException("Download exceeds 25 MB limit")
                }
                dst.write(buf, 0, n)
            }
        }
    }

    fun calculateInSampleSize(width: Int, height: Int, maxDimensionPx: Int): Int {
        var inSampleSize = 1
        if (width > maxDimensionPx || height > maxDimensionPx) {
            val halfW = width / 2
            val halfH = height / 2
            while ((halfW / inSampleSize) >= maxDimensionPx || (halfH / inSampleSize) >= maxDimensionPx) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    /**
     * Downscales pasted images whose width or height exceeds 2048px using
     * BitmapFactory.Options.inSampleSize (and tighter 1536px cap on low-RAM devices)
     * before Base64 JS injection.
     */
    fun downscaleImageBytesIfNeeded(
        rawBytes: ByteArray,
        mimeType: String,
        isLowRam: Boolean = false
    ): Pair<ByteArray, String> {
        if (rawBytes.isEmpty() || mimeType.equals("image/gif", ignoreCase = true)) {
            return rawBytes to mimeType
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        val srcW = bounds.outWidth
        val srcH = bounds.outHeight
        if (srcW <= 2048 && srcH <= 2048) {
            return rawBytes to mimeType
        }
        val targetMax = if (isLowRam) 1536 else 2048
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(srcW, srcH, targetMax)
            if (isLowRam && !mimeType.equals("image/png", ignoreCase = true) && !mimeType.equals("image/webp", ignoreCase = true)) {
                inPreferredConfig = Bitmap.Config.RGB_565
            }
        }
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
            ?: return rawBytes to mimeType
        val scaled = try {
            val w = decoded.width
            val h = decoded.height
            if (w > targetMax || h > targetMax) {
                val scale = targetMax.toFloat() / maxOf(w, h).toFloat()
                val dstW = (w * scale).toInt().coerceAtLeast(1)
                val dstH = (h * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, dstW, dstH, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }
        } catch (e: Throwable) {
            decoded.recycle()
            return rawBytes to mimeType
        }
        return try {
            val out = ByteArrayOutputStream()
            val (format, outMime) = when (mimeType.lowercase(Locale.US)) {
                "image/png" -> Bitmap.CompressFormat.PNG to "image/png"
                "image/webp" -> {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP to "image/webp"
                }
                else -> Bitmap.CompressFormat.JPEG to "image/jpeg"
            }
            if (scaled.compress(format, 90, out)) {
                val encoded = out.toByteArray()
                if (encoded.isNotEmpty()) encoded to outMime else rawBytes to mimeType
            } else {
                rawBytes to mimeType
            }
        } finally {
            scaled.recycle()
        }
    }

    fun saveSharedUriToInbox(context: Context, uri: Uri): String? {
        return try {
            var rawName: String? = null
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && c.moveToFirst()) {
                    rawName = c.getString(idx)
                }
            }
            val safeName = sanitizeFileName(rawName, "shared")
            val usePublic = hasPublicDownloadsWriteAccess(context)
            val targetDir = if (usePublic) getShareInboxDir() else getInternalInboxDir()
            val outFile = uniqueFile(targetDir, safeName)
            context.contentResolver.openInputStream(uri)?.use { src ->
                outFile.outputStream().use { dst -> src.copyTo(dst) }
            } ?: return null
            if (usePublic) {
                "~/storage/shared/Download/AntigravityInbox/${outFile.name}"
            } else {
                "~/inbox/${outFile.name}"
            }
        } catch (_: Exception) {
            null
        }
    }
}
