package net.youcansing.learn2sing.community

import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import net.youcansing.learn2sing.core.AppJson
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** The backend every document and event of the app lives on — the same one the iOS app
 *  talks to, so both apps share one community. */
object Server {
    const val baseURL = "https://echolex.api.phrase-by-phrase.com/api/v1/learn2Sing"

    class Response(val status: Int, val body: ByteArray) {
        val isSuccess: Boolean get() = status in 200..299
        val text: String get() = body.toString(Charsets.UTF_8)
    }

    /** `path` under the base URL with `query` appended, encoded. */
    fun url(path: String, query: List<Pair<String, String>> = emptyList()): String {
        val builder = Uri.parse("$baseURL/$path").buildUpon()
        for ((name, value) in query) builder.appendQueryParameter(name, value)
        return builder.build().toString()
    }

    /** The most a page of community records may weigh: other users' documents, which may
     *  have been posted by hand, so no more of an answer is read than a page could need. */
    const val maxPageBytes = 16_000_000
    /** The most a public profile fetch may weigh. */
    const val maxProfileBytes = 1_000_000

    /** One request; null when it never got an answer (offline, timed out) or when the
     *  answer runs past `maxBytes`. */
    suspend fun request(method: String, url: String, body: ByteArray? = null,
                        contentType: String? = null, maxBytes: Int = Int.MAX_VALUE): Response? = withContext(Dispatchers.IO) {
        try {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.requestMethod = method
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            contentType?.let { connection.setRequestProperty("Content-Type", it) }
            if (body != null) {
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
            } else if (method == "POST") {
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(0)
                connection.outputStream.close()
            }
            val status = connection.responseCode
            // A length the server announces up front settles it before a byte is read.
            if (connection.contentLengthLong > maxBytes) {
                connection.disconnect()
                return@withContext null
            }
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val data = stream?.use { readBounded(it, maxBytes) }
            connection.disconnect()
            if (data == null && stream != null) return@withContext null
            Response(status, data ?: ByteArray(0))
        } catch (e: IOException) {
            Log.w("Server", "$method $url failed: ${e.message}")
            null
        } catch (e: Exception) {
            Log.w("Server", "$method $url failed: $e")
            null
        }
    }

    private fun readBounded(stream: java.io.InputStream, maxBytes: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16_384)
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
            if (out.size() > maxBytes) return null
        }
        return out.toByteArray()
    }

    suspend fun get(url: String, maxBytes: Int = Int.MAX_VALUE) = request("GET", url, maxBytes = maxBytes)
    suspend fun post(url: String, json: String? = null) =
        request("POST", url, json?.toByteArray(Charsets.UTF_8), if (json != null) "application/json" else null)
    suspend fun delete(url: String) = request("DELETE", url)
}

/** A record as returned by the fetch endpoints: the stored document sits in `jsonData`
 *  as a JSON string. */
@Serializable
data class PersistRecord(
    val storageType: String = "",
    val entityId: String = "",
    val jsonData: String = "",
    val customId1: String? = null,
    val customName1: String? = null,
)

fun decodeRecords(text: String): List<PersistRecord>? =
    runCatching { AppJson.decodeFromString(kotlinx.serialization.builtins.ListSerializer(PersistRecord.serializer()), text) }
        .getOrNull()

/** What a user did to a public exercise, posted to the `user-event` endpoint. */
enum class UserEventType(val raw: String) {
    AddLike("ADD_LIKE"),
    RemoveLike("REMOVE_LIKE"),
    AddDownload("ADD_DOWNLOAD"),
    AddPlay("ADD_PLAY"),
}

/**
 * The backend's delete endpoints — the only way anything published actually leaves the
 * server. Every one answers 200 whether or not it matched a row.
 */
object ServerDelete {
    /** Deletes every `storageType` record whose `customId1` is `id`, with its events. */
    suspend fun storage(id: String, storageType: String): Boolean =
        send("delete-storage/$id/$storageType")

    /** Deletes one user's events of one type on one entity. */
    suspend fun events(userID: String, entityID: String, type: UserEventType): Boolean =
        send("delete-events/$userID/$entityID/${type.raw}")

    /** Deletes every event this user has ever posted. */
    suspend fun allEvents(userID: String): Boolean = send("delete-events/$userID")

    private suspend fun send(path: String): Boolean {
        val response = Server.delete(Server.url(path)) ?: return false
        if (!response.isSuccess) Log.w("ServerDelete", "$path failed with status ${response.status}")
        return response.isSuccess
    }
}

/** Posts the messages written on the feedback screen and the community reports. */
object FeedbackSender {
    @Serializable
    private data class MessageBody(val senderEmail: String, val subject: String, val severity: String, val body: String)

    suspend fun send(severity: String, subject: String, message: String, email: String): Boolean {
        val body = Json.encodeToString(MessageBody.serializer(), MessageBody(email, subject, severity, message))
        val response = Server.post(Server.url("message/${DeviceIdentifier.uuidString}/send"), body) ?: return false
        if (!response.isSuccess) Log.w("FeedbackSender", "send failed with status ${response.status}")
        return response.isSuccess
    }
}
