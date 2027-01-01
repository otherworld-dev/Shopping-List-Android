package dev.otherworld.shoppinglist.data.repo

import android.net.Uri
import dev.otherworld.shoppinglist.data.local.AppDatabase
import dev.otherworld.shoppinglist.data.photo.PhotoProcessor
import dev.otherworld.shoppinglist.data.photo.PhotoTooLargeException
import dev.otherworld.shoppinglist.data.remote.OcsService
import dev.otherworld.shoppinglist.data.remote.dto.ScanDto
import dev.otherworld.shoppinglist.domain.scan.JoinOffer
import dev.otherworld.shoppinglist.domain.scan.NameSuggester
import dev.otherworld.shoppinglist.domain.scan.PhotoLayout
import dev.otherworld.shoppinglist.domain.scan.ScanRow
import dev.otherworld.shoppinglist.domain.scan.ScannedLine
import dev.otherworld.shoppinglist.domain.text.SmartInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** The server took the photo but got nothing back from its AI. */
class ScanFailedException : Exception("The photo could not be read")

/**
 * Has the user's own Nextcloud read a photo of a list, with the AI its administrator set up.
 * That can take minutes, so the photo is sent first and the lines are asked for until they're there.
 */
@Singleton
class ScanRepository @Inject constructor(
    private val service: OcsService,
    private val db: AppDatabase,
    private val processor: PhotoProcessor,
    private val listSettings: ListSettingsRepository,
    private val smartInput: SmartInput,
    private val corrections: ScanCorrections,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Sends what [layout] has of the picture at [photo], as a scan for each column.
     * Returns the ids to ask after, left to right.
     */
    suspend fun start(photo: Uri, layout: PhotoLayout): List<Long> {
        val limits = listSettings.scanLimits
        val columns = processor.prepareColumns(photo, layout, limits.maxSide)
        if (columns.any { it.size > limits.maxUploadBytes }) throw PhotoTooLargeException()
        val ids = mutableListOf<Long>()
        try {
            columns.forEach { jpeg ->
                val part = MultipartBody.Part.createFormData("image", "list.jpg", jpeg.toRequestBody("image/jpeg".toMediaType()))
                ids += service.startScan(part).ocs.data.id
            }
        } catch (e: Exception) {
            // Part of a list is no use.
            forget(ids)
            throw e
        }
        return ids
    }

    /** The lines read for scans [ids], once they're all done; empty when there's no list in the photo. */
    suspend fun await(ids: List<Long>): List<ScannedLine> {
        val lines = ids.flatMap { id -> awaitScan { service.getScan(id).ocs.data } }
        return suggest(lines)
    }

    /** [lines] with what each might have meant. */
    suspend fun suggest(lines: List<String>): List<ScannedLine> = withContext(Dispatchers.Default) {
        val suggester = suggester()
        lines.map(suggester::suggest)
    }

    /** Which of [rows] might be one item written over several lines. */
    suspend fun joins(rows: List<ScanRow>): List<JoinOffer> = withContext(Dispatchers.Default) { suggester().joins(rows) }

    private suspend fun suggester(): NameSuggester {
        val known = db.itemDao().allNames() + db.areaDao().getAll().flatMap { it.keywords }
        return NameSuggester(known, corrections.all.value, smartInput)
    }

    /** Takes scans [ids] off the server. They go by themselves after a day, so a failure is no matter. */
    fun forget(ids: List<Long>) {
        val gone = ids.toList()
        scope.launch { gone.forEach { runCatching { service.deleteScan(it) } } }
    }
}

/**
 * Calls [fetch] until the scan is finished. A lost connection or a server error is waited out,
 * as the reading goes on without the phone.
 */
internal suspend fun awaitScan(every: Duration = 2.seconds, limit: Duration = 20.minutes, fetch: suspend () -> ScanDto): List<String> =
    withTimeoutOrNull(limit) {
        var lines: List<String>? = null
        while (lines == null) {
            val scan = try {
                fetch()
            } catch (e: IOException) {
                null
            } catch (e: HttpException) {
                // Gone: too old, or deleted.
                if (e.code() == 404) throw ScanFailedException()
                if (e.code() < 500) throw e
                null
            }
            if (scan?.status == ScanDto.FAILED) throw ScanFailedException()
            if (scan?.status == ScanDto.DONE) lines = scan.lines else delay(every)
        }
        lines
    } ?: throw ScanFailedException()
