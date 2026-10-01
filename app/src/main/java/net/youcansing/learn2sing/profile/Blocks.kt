package net.youcansing.learn2sing.profile

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.youcansing.learn2sing.community.CommunitySync
import net.youcansing.learn2sing.core.AppScope
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.i18n.LanguageManager
import net.youcansing.learn2sing.ui.AlertCenter
import kotlin.math.ceil
import kotlin.math.max

/**
 * Whether the server has blocked this user, and until when. Learned only from a refused
 * write (`error.persist.storage.user.blocked#<days>`); a block takes the profile off the
 * device, and passes on its own at its end date or as soon as a profile post is accepted.
 */
object AccountBlock {
    const val errorToken = "error.persist.storage.user.blocked#"
    private const val day = 86_400.0

    /** When the block ends (seconds since 1970), or null while not blocked. */
    var blockedUntil by mutableStateOf<Double?>(null)
        private set

    private var expiry: Job? = null

    fun init() {
        UserProfile.load().blockedUntil?.let { if (it > now()) schedule(it) }
    }

    private fun now() = System.currentTimeMillis() / 1000.0

    val isBlocked: Boolean get() = blockedUntil?.let { it > now() } ?: false

    fun daysLeft(at: Double = now()): Int {
        val until = blockedUntil ?: return 0
        if (until <= at) return 0
        return max(1, ceil((until - at) / day).toInt())
    }

    fun message(at: Double = now()): String =
        L("Your account is blocked, so your profile has been removed and you can't make exercises public. The block ends in %s.",
          formatted(daysLeft(at)))

    /** The days a refused write's body says the block has left, or null for no block. */
    fun daysLeft(body: String): Double? {
        val marker = body.indexOf(errorToken)
        if (marker < 0) return null
        val number = body.substring(marker + errorToken.length).takeWhile { it.isDigit() || it == '.' }
        return number.toDoubleOrNull() ?: 1.0
    }

    fun record(days: Double, announce: Boolean) {
        val isNews = !isBlocked
        block(now() + max(days, 1.0) * day)
        if (isNews && announce) announce()
    }

    fun restore(until: Double) {
        if (until <= now() || until == blockedUntil) return
        block(until)
    }

    fun lift() {
        if (blockedUntil == null) return
        expiry?.cancel()
        expiry = null
        blockedUntil = null
        val profile = UserProfile.load().copy(blockedUntil = null)
        profile.save()
        ProfileSync.scheduleUpload()
    }

    fun rewrite() {
        val until = blockedUntil ?: return
        if (!isBlocked) return
        UserProfile.load().copy(blockedUntil = until).save()
    }

    private fun block(until: Double) {
        val profile = UserProfile.load().copy(
            username = "", profileDescription = null, joinDatePublic = null, blockedUntil = until)
        profile.save()
        schedule(until)
        if (ProfilePictureStore.document != null) ProfilePictureStore.removePicture()
        ProfileSync.scheduleUpload()
        CommunitySync.scheduleUpload()
    }

    private fun schedule(until: Double) {
        blockedUntil = until
        expiry?.cancel()
        expiry = AppScope.launch {
            delay(max(0.0, (until - now()) * 1000).toLong())
            lift()
        }
    }

    private fun formatted(days: Int): String =
        MeasureFormat.getInstance(LanguageManager.language.locale, MeasureFormat.FormatWidth.WIDE)
            .format(Measure(days, MeasureUnit.DAY))

    private fun announce() {
        AlertCenter.show(L("Account Blocked"), message())
    }
}

/** The other users this user has blocked from the report sheet. */
object BlockedUsers {
    var users by mutableStateOf<List<BlockedUser>>(emptyList())
        private set

    val ids: Set<String> get() = users.map { it.id }.toSet()

    fun init() {
        users = UserProfile.load().blockedUsers ?: emptyList()
    }

    fun contains(userID: String?): Boolean = userID != null && users.any { it.id == userID }

    fun hides(publicExerciseID: java.util.UUID): Boolean = contains(CommunitySync.uploaderID(publicExerciseID))

    fun block(user: BlockedUser) {
        if (user.id.isEmpty() || contains(user.id)) return
        users = users + user
        save()
    }

    fun unblock(userID: String) {
        if (!contains(userID)) return
        users = users.filter { it.id != userID }
        save()
    }

    fun merge(restored: List<BlockedUser>?) {
        val missing = (restored ?: emptyList()).filter { it.id.isNotEmpty() && !contains(it.id) }
        if (missing.isEmpty()) return
        users = users + missing
        save()
    }

    fun forget() {
        if (users.isEmpty()) return
        users = emptyList()
    }

    private fun save() {
        UserProfile.load().copy(blockedUsers = users.ifEmpty { null }).save()
        ProfileSync.scheduleUpload()
    }
}
