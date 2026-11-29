package com.studysnap.app.data

import com.google.android.gms.tasks.Task
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.Blob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** A versioned cloud copy. Document bytes and local Android file URIs are not uploaded. */
internal data class CloudCopy(val revision: String, val payload: String)
internal class CloudSyncConflict : Exception("The cloud copy changed on another device.")
internal class CloudCopyTooLarge : IllegalArgumentException("The study library is too large for a cloud backup.")

private const val MAX_PACKED_BYTES = 850_000
private const val MAX_UNPACKED_BYTES = 10_000_000

private fun packCloudPayload(payload: String): ByteArray {
    val bytes = payload.toByteArray(Charsets.UTF_8)
    if (bytes.size > MAX_UNPACKED_BYTES) throw CloudCopyTooLarge()
    val output = ByteArrayOutputStream()
    GZIPOutputStream(output).use { it.write(bytes) }
    return output.toByteArray().also { if (it.size > MAX_PACKED_BYTES) throw CloudCopyTooLarge() }
}

private fun unpackCloudPayload(bytes: ByteArray): String {
    require(bytes.size <= MAX_PACKED_BYTES) { "Invalid cloud data size" }
    val output = ByteArrayOutputStream()
    GZIPInputStream(ByteArrayInputStream(bytes)).use { input ->
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count == -1) break
            require(output.size() + count <= MAX_UNPACKED_BYTES) { "Invalid cloud data size" }
            output.write(buffer, 0, count)
        }
    }
    return output.toString(Charsets.UTF_8.name())
}

internal class CloudSyncRepository(private val uid: String) {
    private val document = FirebaseFirestore.getInstance().collection("users").document(uid)
        .collection("study_sync").document("library")

    private fun checkAccount() {
        check(FirebaseAuth.getInstance().currentUser?.uid == uid) { "The signed-in account changed." }
    }

    suspend fun delete() { document.delete().awaitResult() }

    /** Always consult the server: a cache miss must never be mistaken for a new account. */
    suspend fun read(): CloudCopy? {
        checkAccount()
        val snapshot = document.get(Source.SERVER).awaitResult()
        checkAccount()
        if (!snapshot.exists()) return null
        val revision = snapshot.getString("revision") ?: error("Invalid cloud revision")
        val payload = when (snapshot.getLong("schema")) {
            1L -> snapshot.getString("payload") ?: error("Invalid cloud data")
            2L -> {
                val packed = snapshot.getBlob("payload_gzip")?.toBytes() ?: error("Invalid cloud data")
                withContext(Dispatchers.Default) { unpackCloudPayload(packed) }
            }
            else -> error("Unsupported cloud data format")
        }
        checkAccount()
        require(revision.isNotBlank())
        return CloudCopy(revision, payload)
    }

    /** Refuses to overwrite a version the caller has not explicitly read. */
    suspend fun write(expectedRevision: String?, payload: String): String {
        checkAccount()
        val packed = withContext(Dispatchers.Default) { packCloudPayload(payload) }
        checkAccount()
        val revision = UUID.randomUUID().toString()
        FirebaseFirestore.getInstance().runTransaction { transaction ->
            val current = transaction.get(document)
            val actual = if (current.exists()) current.getString("revision")
                ?: error("Invalid cloud revision") else null
            if (actual != expectedRevision) throw CloudSyncConflict()
            transaction.set(document, mapOf("revision" to revision, "payload_gzip" to Blob.fromBytes(packed), "schema" to 2))
        }.awaitResult()
        checkAccount()
        return revision
    }
}

private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { if (continuation.isActive) continuation.resume(it) }
    addOnFailureListener { if (continuation.isActive) continuation.resumeWithException(it) }
    addOnCanceledListener { continuation.cancel() }
}
