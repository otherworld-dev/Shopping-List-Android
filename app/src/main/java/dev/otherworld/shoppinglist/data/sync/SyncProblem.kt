package dev.otherworld.shoppinglist.data.sync

import retrofit2.HttpException
import java.io.IOException
import javax.net.ssl.SSLException

/** Why queued changes aren't reaching a server, in terms the person using the app can act on. */
enum class SyncProblemKind {
    /** No answer at all: offline, wrong address, server down, timed out. */
    UNREACHABLE,

    /** The connection was made but the secure (TLS) part failed. */
    SECURE_CONNECTION,

    /** The server answered with an error of its own (5xx) or asked the app to slow down (429). */
    SERVER,

    /** The server no longer accepts this login (401), e.g. the app password was revoked. */
    SIGNED_OUT,

    /** The server has no Shopping List app, so the queue isn't sent until it has. */
    APP_MISSING,

    /** The server answered and turned the change down. */
    REJECTED,
}

/**
 * The change at the front of a destination's queue, which everything after it waits behind.
 * [name] is the item or list it's about, when the phone still has it.
 */
data class StuckChange(val seq: Long, val entity: String, val type: String, val name: String?)

/**
 * What last went wrong sending a destination's queue. [detail] is the raw reason (HTTP status
 * and the server's message, or the exception), shown as a detail for anyone reporting a problem.
 * [since] is when this run of failures began, so a one-off blip needn't be shown.
 */
data class SyncProblem(
    val kind: SyncProblemKind,
    val detail: String,
    val change: StuckChange? = null,
    val since: Long = System.currentTimeMillis(),
)

/** Builds the problem for a failed send of [change]. */
fun problemOf(e: Throwable?, change: StuckChange?): SyncProblem =
    SyncProblem(kindOf(e), detailOf(e), change)

internal fun kindOf(e: Throwable?): SyncProblemKind = when {
    e is SSLException -> SyncProblemKind.SECURE_CONNECTION
    e is IOException -> SyncProblemKind.UNREACHABLE
    e is HttpException && e.code() == 401 -> SyncProblemKind.SIGNED_OUT
    e is HttpException && (e.code() in 500..599 || e.code() == 429) -> SyncProblemKind.SERVER
    else -> SyncProblemKind.REJECTED
}

internal fun detailOf(e: Throwable?): String = when (e) {
    null -> "Unknown error"
    is HttpException -> {
        // The OCS body carries the controller's message ("Item not found", ...). It's read once,
        // here; nothing else reads a failed send's body.
        val body = runCatching { e.response()?.errorBody()?.string() }.getOrNull()
        val message = body?.let(::ocsMessage)
        if (message.isNullOrBlank()) "HTTP ${e.code()}" else "HTTP ${e.code()}: $message"
    }
    else -> listOfNotNull(e.javaClass.simpleName, e.message?.take(MAX_DETAIL)).joinToString(": ")
}

/**
 * The first non-empty "message" in an OCS or plain JSON error body. OCS puts an often empty one
 * in its meta block before the controller's own in data, so empty ones are skipped.
 */
internal fun ocsMessage(body: String): String? =
    Regex("\"message\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(body)
        .map { it.groupValues[1] }
        .firstOrNull { it.isNotBlank() }
        ?.replace("\\\"", "\"")?.replace("\\/", "/")?.take(MAX_DETAIL)

private const val MAX_DETAIL = 200
