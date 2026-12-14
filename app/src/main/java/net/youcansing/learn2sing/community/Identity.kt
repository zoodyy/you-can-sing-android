package net.youcansing.learn2sing.community

import android.content.Context
import android.content.SharedPreferences
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID

/**
 * A per-install UUID that survives the app being deleted and installed again — what the
 * iOS app keeps in the Keychain for the same reason: it is the key to this user's private
 * backup on the server, which a reinstall restores the library from.
 *
 * Android has no keychain that outlives an uninstall, so the id lives in a small
 * preferences file of its own which is the one thing the app hands to Android's backup
 * (see res/xml/backup_rules.xml): a reinstall on the same Google account gets it back
 * before the app first runs, and with it the user's backup. Nothing else is backed up,
 * so a reinstall otherwise starts fresh, exactly as it does on iOS.
 */
object DeviceIdentifier {
    private const val prefsName = "device_identity"
    private const val key = "deviceID"
    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    }

    /** The stored UUID, generated and persisted on first access. Upper case, like the
     *  `uuidString` the iOS app stores. */
    val uuidString: String
        @Synchronized get() {
            prefs.getString(key, null)?.let { return it }
            val fresh = UUID.randomUUID().toString().uppercase(Locale.ROOT)
            prefs.edit().putString(key, fresh).commit()
            return fresh
        }
}

/**
 * Deterministic, one-way public identifiers derived from the private device and exercise
 * ids: RFC 4122 version-5 UUIDs under the same namespace the iOS app uses, so an exercise
 * or a user keeps the same public id whichever app published it, and the private id — the
 * key to the user's backup — never travels over the public endpoints.
 */
object PublicIdentifier {
    private val namespace = UUID.fromString("6C7E2A9B-4F13-5D8A-B0E6-1A2C3D4E5F60")

    /** This install's public user id — safe to expose on the Community feed. */
    val user: String by lazy { derived(DeviceIdentifier.uuidString) }

    /** The public id an exercise is published under, as a string. */
    fun exerciseID(rawUUIDString: String): String = derived(rawUUIDString)

    /** The public id an exercise is published under, as a UUID. */
    fun exercise(id: UUID): UUID = UUID.fromString(derived(id.toString()))

    /** The public id a bundled exercise is rated under once this user has edited it, in
     *  place of the one `exercise` derives, which every install shares because the
     *  bundle's ids are fixed (see `ExerciseStore.ratingID`). The device id goes into it
     *  as well, so it belongs to this install alone and stays the same after a reinstall. */
    fun editedBundledExercise(id: UUID): UUID =
        UUID.fromString(derived("edited-bundled/${DeviceIdentifier.uuidString}/${id.toString().uppercase(Locale.ROOT)}"))

    private fun derived(name: String): String {
        val input = ByteBuffer.allocate(16)
            .putLong(namespace.mostSignificantBits)
            .putLong(namespace.leastSignificantBits)
            .array() + name.lowercase(Locale.ROOT).toByteArray(Charsets.UTF_8)
        val bytes = MessageDigest.getInstance("SHA-1").digest(input).copyOf(16)
        bytes[6] = ((bytes[6].toInt() and 0x0F) or 0x50).toByte()
        bytes[8] = ((bytes[8].toInt() and 0x3F) or 0x80).toByte()
        val buffer = ByteBuffer.wrap(bytes)
        return UUID(buffer.long, buffer.long).toString().lowercase(Locale.ROOT)
    }
}
