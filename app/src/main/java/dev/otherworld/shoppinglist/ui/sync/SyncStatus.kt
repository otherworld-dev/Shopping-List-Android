package dev.otherworld.shoppinglist.ui.sync

import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.otherworld.shoppinglist.R
import dev.otherworld.shoppinglist.data.sync.MutationEntities
import dev.otherworld.shoppinglist.data.sync.MutationTypes
import dev.otherworld.shoppinglist.data.sync.SyncProblem
import dev.otherworld.shoppinglist.data.sync.SyncProblemKind
import dev.otherworld.shoppinglist.ui.common.UiText
import dev.otherworld.shoppinglist.ui.common.errorText

/** What a sync problem means for the person using the app. */
fun SyncProblem.message(): UiText = UiText(
    when (kind) {
        SyncProblemKind.UNREACHABLE -> R.string.sync_problem_unreachable
        SyncProblemKind.SECURE_CONNECTION -> R.string.sync_problem_secure
        SyncProblemKind.SERVER -> R.string.sync_problem_server
        SyncProblemKind.SIGNED_OUT -> R.string.sync_problem_signed_out
        SyncProblemKind.APP_MISSING -> R.string.sync_problem_app_missing
        SyncProblemKind.REJECTED -> R.string.sync_problem_rejected
    },
)

/**
 * Whether the banner shows [problem]: once it has lasted [graceMs] (a single dropped request
 * is normal on a phone and fixes itself), or straight away when the user asked for a sync
 * ([forcedAt]) since it began, or when waiting can't fix it.
 */
fun showsBanner(problem: SyncProblem?, now: Long, forcedAt: Long?, graceMs: Long = BANNER_GRACE_MS): Boolean {
    problem ?: return false
    if (problem.kind == SyncProblemKind.SIGNED_OUT || problem.kind == SyncProblemKind.SECURE_CONNECTION) return true
    if (forcedAt != null && forcedAt >= problem.since) return true
    return now - problem.since >= graceMs
}

const val BANNER_GRACE_MS = 60_000L

/** Whether skipping is offered: pointless when the server can't be reached at all. */
fun canSkip(problem: SyncProblem): Boolean {
    val change = problem.change ?: return false
    if (change.entity == MutationEntities.LIST && change.type == MutationTypes.CREATE) return false
    return problem.kind == SyncProblemKind.SERVER || problem.kind == SyncProblemKind.REJECTED
}

/**
 * The one line a refresh ends on (#44: it used to end on nothing). [pullError] is the fetch
 * failing; [waiting] is how many changes are still queued after sending them first.
 */
fun refreshNotice(waiting: Int, pullError: Throwable?, allLists: Boolean): UiText = when {
    pullError != null && waiting > 0 && errorText(pullError).id == R.string.error_offline ->
        UiText(R.string.sync_refresh_offline_waiting)
    pullError != null -> errorText(pullError)
    waiting > 0 -> UiText(R.string.sync_refresh_waiting)
    allLists -> UiText(R.string.sync_refresh_lists_done)
    else -> UiText(R.string.sync_refresh_list_done)
}

@Composable
fun SyncProblemBanner(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            // Edge to edge, the banner is the top of the window: its colour runs up behind the
            // status bar and its text starts below it.
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.CloudOff, contentDescription = null)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.sync_banner), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** The problem, what's waiting, and the ways out of it. */
@Composable
fun SyncDetailsDialog(
    problem: SyncProblem,
    waiting: Int,
    lastSynced: Long?,
    onTryAgain: () -> Unit,
    onSkip: (seq: Long) -> Unit,
    onDismiss: () -> Unit,
) {
    // The change named when Skip was tapped; a later one mustn't be dropped in its place.
    var skipSeq by remember { mutableStateOf<Long?>(null) }
    skipSeq?.let { seq ->
        AlertDialog(
            onDismissRequest = { skipSeq = null },
            title = { Text(stringResource(R.string.sync_skip_title)) },
            text = { Text(stringResource(R.string.sync_skip_body)) },
            confirmButton = {
                TextButton(onClick = { skipSeq = null; onSkip(seq) }) {
                    Text(stringResource(R.string.sync_skip), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { skipSeq = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sync_dialog_title)) },
        text = {
            ProblemBody(problem, extra = {
                if (waiting > 0) Text(pluralStringResource(R.plurals.sync_dialog_waiting, waiting, waiting))
                if (lastSynced != null) {
                    val context = LocalContext.current
                    val time = DateUtils.formatDateTime(context, lastSynced, DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_DATE)
                    Text(stringResource(R.string.sync_last_synced, time))
                }
            })
        },
        confirmButton = { TextButton(onClick = onTryAgain) { Text(stringResource(R.string.sync_try_again)) } },
        dismissButton = {
            Row {
                if (canSkip(problem)) {
                    TextButton(onClick = { skipSeq = problem.change?.seq }) { Text(stringResource(R.string.sync_skip)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.sync_close)) }
            }
        },
    )
}

/** A change the app gave up on, held until it's been seen. */
@Composable
fun SyncDroppedDialog(problem: SyncProblem, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sync_dropped_title)) },
        text = { ProblemBody(problem, nameRes = R.string.sync_dropped_named, lead = { Text(stringResource(R.string.sync_dropped_body)) }) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) } },
    )
}

@Composable
private fun ProblemBody(
    problem: SyncProblem,
    @StringRes nameRes: Int = R.string.sync_stuck_named,
    lead: @Composable () -> Unit = { Text(problem.message().let { stringResource(it.id) }) },
    extra: @Composable () -> Unit = {},
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        lead()
        problem.change?.name?.let { Text(stringResource(nameRes, it)) }
        extra()
        // Selectable, so it can be copied into an issue.
        SelectionContainer {
            Text(
                stringResource(R.string.sync_detail, problem.detail),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
