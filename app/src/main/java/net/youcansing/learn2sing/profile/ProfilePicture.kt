package net.youcansing.learn2sing.profile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import net.youcansing.learn2sing.community.CommunitySync
import net.youcansing.learn2sing.community.PublicIdentifier
import net.youcansing.learn2sing.core.AppJson
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.core.encodeSorted
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** How the picture sits inside its round frame: a scale relative to the framing that
 *  exactly fills the circle, and offsets as fractions of the circle's side (positive
 *  right and down). */
@Serializable
data class ProfilePictureAlignment(val scale: Double = 1.0, val offsetX: Double = 0.0, val offsetY: Double = 0.0) {
    fun limits(aspect: Double): Pair<Double, Double> {
        val width = (if (aspect >= 1) aspect else 1.0) * scale
        val height = (if (aspect >= 1) 1.0 else 1 / aspect) * scale
        return max(0.0, (width - 1) / 2) to max(0.0, (height - 1) / 2)
    }

    fun clamped(aspect: Double): ProfilePictureAlignment {
        val s = min(max(scale, 1.0), ProfilePictureCodec.maxZoom)
        val limit = copy(scale = s).limits(aspect)
        return ProfilePictureAlignment(
            s,
            min(max(offsetX, -limit.first), limit.first),
            min(max(offsetY, -limit.second), limit.second))
    }

    companion object {
        val identity = ProfilePictureAlignment()
    }
}

/** The picture as it travels in the PUBLIC_PROFILE document: two Base64 images — the
 *  whole picture and the round rendition with the alignment applied. The iOS app writes
 *  AVIF; Android has no AVIF encoder, so this one writes WebP, which iOS reads as well,
 *  and reads both. */
@Serializable
data class ProfilePictureDoc(val full: String, val thumb: String, val alignment: ProfilePictureAlignment? = null) {
    /** Whether both renditions are no bigger than this app ever makes them, with room to
     *  spare. A picture in another user's public profile that is bigger was not made by
     *  this app, and isn't decoded. */
    val isWithinLimits: Boolean
        get() = full.toByteArray(Charsets.UTF_8).size <= 2 * ProfilePictureCodec.fullBudget &&
            thumb.toByteArray(Charsets.UTF_8).size <= 2 * ProfilePictureCodec.thumbBudget
}

object ProfilePictureCodec {
    const val fullMaxPixels = 1024
    const val thumbPixels = 192
    const val maxZoom = 4.0
    const val fullBudget = 34_000
    const val thumbBudget = 8_000
    private val qualities = listOf(80, 65, 50, 40, 30, 22)
    // WebP needs a few more steps down than AVIF to fit the same budget.
    private val fullSizes = listOf(1024, 896, 768, 640, 512, 448, 384, 320, 256)

    /** Decodes picked photo data, scaled so its longest side is at most `maxPixels`,
     *  with any orientation it was tagged with baked in. */
    fun decode(data: ByteArray, maxPixels: Int): Bitmap? = runCatching {
        val source = ImageDecoder.createSource(ByteBuffer.wrap(data))
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            val factor = maxPixels.toDouble() / max(w, h)
            if (factor < 1) decoder.setTargetSize(max(1, (w * factor).roundToInt()), max(1, (h * factor).roundToInt()))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }.getOrNull() ?: runCatching { BitmapFactory.decodeByteArray(data, 0, data.size) }.getOrNull()

    fun square(source: Bitmap, side: Int, alignment: ProfilePictureAlignment): Bitmap {
        val aspect = source.width.toDouble() / source.height
        val aligned = alignment.clamped(aspect)
        val size = side.toDouble()
        val fill = max(size / source.width, size / source.height) * aligned.scale
        val width = source.width * fill
        val height = source.height * fill
        val output = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(android.graphics.Color.BLACK)
        val x = (size - width) / 2 + aligned.offsetX * size
        val y = (size - height) / 2 + aligned.offsetY * size
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        canvas.drawBitmap(source, null, RectF(x.toFloat(), y.toFloat(), (x + width).toFloat(), (y + height).toFloat()), paint)
        return output
    }

    private fun encode(image: Bitmap, quality: Int): ByteArray {
        val out = ByteArrayOutputStream()
        image.compress(Bitmap.CompressFormat.WEBP_LOSSY, quality, out)
        return out.toByteArray()
    }

    private fun base64Length(count: Int) = (count + 2) / 3 * 4

    private fun encodeWithin(image: Bitmap, budget: Int): ByteArray? {
        fun fitting(q: Int) = encode(image, q).takeIf { base64Length(it.size) <= budget }
        fitting(qualities.first())?.let { return it }
        val floor = fitting(qualities.last()) ?: return null
        for (q in qualities.drop(1).dropLast(1)) fitting(q)?.let { return it }
        return floor
    }

    private fun scaled(image: Bitmap, maxPixels: Int): Bitmap {
        val factor = maxPixels.toDouble() / max(image.width, image.height)
        if (factor >= 1) return image
        return Bitmap.createScaledBitmap(image, max(1, (image.width * factor).roundToInt()),
            max(1, (image.height * factor).roundToInt()), true)
    }

    fun renditions(data: ByteArray, alignment: ProfilePictureAlignment): ProfilePictureDoc? {
        val original = decode(data, fullMaxPixels) ?: return null
        var full: ByteArray? = null
        for (pixels in fullSizes) {
            full = encodeWithin(scaled(original, pixels), fullBudget)
            if (full != null) break
        }
        val fullData = full ?: return null
        val source = decode(fullData, fullMaxPixels) ?: return null
        val thumb = encodeWithin(square(source, thumbPixels, alignment), thumbBudget) ?: return null
        val aspect = source.width.toDouble() / source.height
        return ProfilePictureDoc(
            Base64.encodeToString(fullData, Base64.NO_WRAP),
            Base64.encodeToString(thumb, Base64.NO_WRAP),
            alignment.clamped(aspect))
    }

    fun realigned(document: ProfilePictureDoc, alignment: ProfilePictureAlignment): ProfilePictureDoc? {
        val data = runCatching { Base64.decode(document.full, Base64.DEFAULT) }.getOrNull() ?: return null
        val source = decode(data, fullMaxPixels) ?: return null
        val thumb = encodeWithin(square(source, thumbPixels, alignment), thumbBudget) ?: return null
        val aspect = source.width.toDouble() / source.height
        return document.copy(thumb = Base64.encodeToString(thumb, Base64.NO_WRAP), alignment = alignment.clamped(aspect))
    }

    /** Decodes a Base64 picture (AVIF from iOS, WebP from Android) for display. */
    fun image(base64: String?): ImageBitmap? {
        val data = base64?.let { runCatching { Base64.decode(it, Base64.DEFAULT) }.getOrNull() } ?: return null
        return decode(data, 2048)?.asImageBitmap()
    }
}

/** This device's own profile picture: the renditions on disk, the decoded images the
 *  screens draw, and the one place that changes either. */
object ProfilePictureStore {
    const val restoreCheckedKey = "profilePictureRestoreChecked"
    private lateinit var file: File

    var document by mutableStateOf<ProfilePictureDoc?>(null)
        private set
    var thumb by mutableStateOf<ImageBitmap?>(null)
        private set
    var full by mutableStateOf<ImageBitmap?>(null)
        private set

    val alignment: ProfilePictureAlignment get() = document?.alignment ?: ProfilePictureAlignment.identity

    var isResolved = false
        private set

    fun init(context: Context) {
        file = File(context.filesDir, "profilePicture.json")
        val stored = if (file.exists()) runCatching {
            AppJson.decodeFromString(ProfilePictureDoc.serializer(), file.readText())
        }.getOrNull() else null
        if (stored != null) {
            document = stored
            thumb = ProfilePictureCodec.image(stored.thumb)
            isResolved = true
        } else {
            isResolved = Defaults.bool(restoreCheckedKey) ?: false
        }
    }

    fun loadFull() {
        if (full != null) return
        full = ProfilePictureCodec.image(document?.full)
    }

    suspend fun setPicture(data: ByteArray): Boolean {
        val encoded = withContext(Dispatchers.Default) {
            ProfilePictureCodec.renditions(data, ProfilePictureAlignment.identity)
        } ?: return false
        apply(encoded)
        return true
    }

    suspend fun setAlignment(alignment: ProfilePictureAlignment) {
        val document = document ?: return
        if (alignment == (document.alignment ?: ProfilePictureAlignment.identity)) return
        val encoded = withContext(Dispatchers.Default) { ProfilePictureCodec.realigned(document, alignment) } ?: return
        apply(encoded)
    }

    fun removePicture() {
        document = null
        thumb = null
        full = null
        isResolved = true
        file.delete()
        CommunitySync.scheduleUpload()
    }

    suspend fun restoreIfNeeded() {
        if (isResolved) return
        if (AccountBlock.isBlocked) {
            isResolved = true
            Defaults.set(restoreCheckedKey, true)
            return
        }
        val fetch = CommunitySync.fetchPublicProfile(PublicIdentifier.user)
        if (fetch !is CommunitySync.ProfileFetch.Answered) return
        if (isResolved) return
        isResolved = true
        Defaults.set(restoreCheckedKey, true)
        val picture = fetch.doc?.picture ?: return
        document = picture
        thumb = ProfilePictureCodec.image(picture.thumb)
        write(picture)
    }

    private fun apply(document: ProfilePictureDoc) {
        this.document = document
        thumb = ProfilePictureCodec.image(document.thumb)
        full = null
        isResolved = true
        write(document)
        CommunitySync.scheduleUpload()
    }

    private fun write(document: ProfilePictureDoc) {
        runCatching { file.writeText(encodeSorted(ProfilePictureDoc.serializer(), document)) }
    }
}
