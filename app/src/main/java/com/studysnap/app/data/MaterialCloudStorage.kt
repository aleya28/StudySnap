package com.studysnap.app.data

import android.content.Context
import android.net.Uri
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// Keep cloud file uploads disabled until storage policies and account isolation are verified.
internal const val MATERIAL_CLOUD_ENABLED = false

/** Private objects are immutable and addressed by account and a random identifier. */
internal class MaterialCloudStorage(private val context: Context, private val uid: String) {
    private val base = "https://odxoljkmatufelnydjoj.supabase.co/storage/v1/object"
    private val publishableKey = "sb_publishable__BvFWNOzCpBGwT5x7R354Q_neWwZJcS"
    private val limit = 20L * 1024 * 1024

    private suspend fun token(): String {
        val user = FirebaseAuth.getInstance().currentUser
        check(user?.uid == uid) { "Account changed" }
        return suspendCancellableCoroutine { continuation ->
            user.getIdToken(false).addOnSuccessListener { result ->
                val token = result.token
                if (continuation.isActive) {
                    if (token == null) continuation.resumeWithException(IllegalStateException("No account token"))
                    else continuation.resume(token)
                }
            }.addOnFailureListener { if (continuation.isActive) continuation.resumeWithException(it) }
        }
    }

    private fun connection(path: String, bearer: String, method: String): HttpURLConnection {
        require(path.startsWith("$uid/") && path.substringAfter('/').matches(Regex("[a-f0-9-]{36}")))
        val prefix = if (method == "GET") "$base/authenticated" else base
        return (URL("$prefix/study-materials/$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 30000
            readTimeout = 60000
            setRequestProperty("apikey", publishableKey)
            setRequestProperty("Authorization", "Bearer $bearer")
        }
    }

    suspend fun upload(uri: String, mime: String): String {
        val bearer = token()
        val path = "$uid/${UUID.randomUUID()}"
        withContext(Dispatchers.IO) {
            val connection = connection(path, bearer, "POST")
            try {
                connection.doOutput = true
                connection.setChunkedStreamingMode(8192)
                connection.setRequestProperty("Content-Type", mime.ifBlank { "application/octet-stream" })
                context.contentResolver.openInputStream(Uri.parse(uri)).use { input ->
                    checkNotNull(input) { "File unavailable" }
                    connection.outputStream.use { output ->
                        val buffer = ByteArray(8192); var total = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= limit) { "File exceeds 20 MB" }
                            output.write(buffer, 0, count)
                        }
                    }
                }
                check(connection.responseCode in 200..299) { "File upload failed (${connection.responseCode})" }
            } finally { connection.disconnect() }
        }
        check(FirebaseAuth.getInstance().currentUser?.uid == uid) { "Account changed" }
        return path
    }

    suspend fun download(path: String): File {
        val bearer = token()
        return withContext(Dispatchers.IO) {
            val file = File(context.cacheDir, "cloud_materials/${UUID.randomUUID()}")
            file.parentFile?.mkdirs()
            val connection = connection(path, bearer, "GET")
            try {
                check(connection.responseCode in 200..299) { "File download failed (${connection.responseCode})" }
                connection.inputStream.use { input -> file.outputStream().use { output ->
                    val buffer = ByteArray(8192); var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count; require(total <= limit) { "File exceeds 20 MB" }
                        output.write(buffer, 0, count)
                    }
                } }
                check(FirebaseAuth.getInstance().currentUser?.uid == uid) { "Account changed" }
                file
            } catch (e: Exception) { file.delete(); throw e }
            finally { connection.disconnect() }
        }
    }

    suspend fun delete(path: String) {
        if (path.isBlank()) return
        val bearer = token()
        withContext(Dispatchers.IO) {
            val connection = connection(path, bearer, "DELETE")
            try {
                check(connection.responseCode in 200..299 || connection.responseCode == 404) {
                    "File deletion failed (${connection.responseCode})"
                }
            } finally { connection.disconnect() }
        }
        check(FirebaseAuth.getInstance().currentUser?.uid == uid) { "Account changed" }
    }
}
