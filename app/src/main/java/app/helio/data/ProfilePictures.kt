package app.helio.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.AtomicFile
import app.helio.R
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal enum class Portrait(val drawable: Int) {
    Fox(R.drawable.avatar_fox), Whale(R.drawable.avatar_whale), Owl(R.drawable.avatar_owl),
    Tiger(R.drawable.avatar_tiger), Crane(R.drawable.avatar_crane)
}

internal data class Picture(
    val preset: Portrait = Portrait.Fox,
    val photo: Bitmap? = null,
    val busy: Boolean = false,
    val error: Boolean = false,
)

/** One atomic, app-private file. Picking a preset replaces the previous thumbnail.
 * No URI permission, EXIF data or full-resolution original is kept after import. */
internal class ProfilePictures(private val context: Context, private val scope: CoroutineScope) {
    private val file by lazy { AtomicFile(File(context.noBackupFilesDir, "profile-picture")) }
    private val lock = Mutex()
    private val current = MutableStateFlow(Picture(busy = true))
    val state = current.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            lock.withLock {
                current.value = try {
                    DataInputStream(file.openRead()).use { input ->
                        val id = input.readUTF()
                        if (id == "photo") Picture(photo = requireNotNull(BitmapFactory.decodeStream(input)))
                        else Picture(preset = Portrait.valueOf(id))
                    }
                } catch (_: java.io.FileNotFoundException) {
                    Picture()
                } catch (_: Exception) {
                    Picture(error = true)
                }
            }
        }
    }

    fun select(preset: Portrait) = update { Picture(preset) }

    fun choose(uri: Uri) = update {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val image = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val width = info.size.width
            val height = info.size.height
            val scale = minOf(1.0, 1024.0 / maxOf(width, height))
            decoder.setTargetSize((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val side = minOf(image.width, image.height)
        val square = Bitmap.createBitmap(image, (image.width - side) / 2, (image.height - side) / 2, side, side)
        Picture(photo = if (side > 512) Bitmap.createScaledBitmap(square, 512, 512, true) else square)
    }

    private fun update(create: () -> Picture) {
        scope.launch(Dispatchers.IO) {
            lock.withLock {
                val previous = current.value
                current.value = previous.copy(busy = true, error = false)
                try {
                    val next = create()
                    val stream = file.startWrite()
                    try {
                        val out = DataOutputStream(stream)
                        out.writeUTF(if (next.photo == null) next.preset.name else "photo")
                        if (next.photo != null) check(next.photo.compress(Bitmap.CompressFormat.JPEG, 93, out))
                        out.flush()
                        file.finishWrite(stream)
                    } catch (e: Exception) {
                        file.failWrite(stream)
                        throw e
                    }
                    current.value = next
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    current.value = previous.copy(busy = false, error = true)
                }
            }
        }
    }
}
