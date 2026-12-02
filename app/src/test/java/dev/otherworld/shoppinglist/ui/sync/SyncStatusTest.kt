package dev.otherworld.shoppinglist.ui.sync

import dev.otherworld.shoppinglist.R
import dev.otherworld.shoppinglist.data.sync.MutationEntities
import dev.otherworld.shoppinglist.data.sync.MutationTypes
import dev.otherworld.shoppinglist.data.sync.StuckChange
import dev.otherworld.shoppinglist.data.sync.SyncProblem
import dev.otherworld.shoppinglist.data.sync.SyncProblemKind
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

class SyncStatusTest {

    private fun problem(kind: SyncProblemKind, since: Long = 1_000, change: StuckChange? = tick) =
        SyncProblem(kind, "detail", change, since)

    private val tick = StuckChange(1, MutationEntities.ITEM, MutationTypes.CHECK, "Milk")

    @Test
    fun `no problem, no banner`() {
        assertFalse(showsBanner(null, now = 1_000_000, forcedAt = null))
    }

    @Test
    fun `a fresh problem waits out the grace period`() {
        val p = problem(SyncProblemKind.UNREACHABLE, since = 1_000)
        assertFalse(showsBanner(p, now = 1_000 + BANNER_GRACE_MS - 1, forcedAt = null))
        assertTrue(showsBanner(p, now = 1_000 + BANNER_GRACE_MS, forcedAt = null))
    }

    @Test
    fun `a problem the user's own sync found shows at once`() {
        val p = problem(SyncProblemKind.SERVER, since = 1_000)
        assertTrue(showsBanner(p, now = 1_500, forcedAt = 1_200))
    }

    @Test
    fun `a sync asked for before the problem began doesn't count`() {
        val p = problem(SyncProblemKind.SERVER, since = 1_000)
        assertFalse(showsBanner(p, now = 1_500, forcedAt = 900))
    }

    @Test
    fun `waiting won't fix a refused login or a bad certificate, so they show at once`() {
        assertTrue(showsBanner(problem(SyncProblemKind.SIGNED_OUT), now = 1_000, forcedAt = null))
        assertTrue(showsBanner(problem(SyncProblemKind.SECURE_CONNECTION), now = 1_000, forcedAt = null))
    }

    @Test
    fun `a change the server fails or rejects can be skipped`() {
        assertTrue(canSkip(problem(SyncProblemKind.SERVER)))
        assertTrue(canSkip(problem(SyncProblemKind.REJECTED)))
    }

    @Test
    fun `nothing to skip when the server can't be reached or there's no change named`() {
        assertFalse(canSkip(problem(SyncProblemKind.UNREACHABLE)))
        assertFalse(canSkip(problem(SyncProblemKind.SIGNED_OUT)))
        assertFalse(canSkip(problem(SyncProblemKind.SERVER, change = null)))
    }

    @Test
    fun `a list that was never created can't be skipped`() {
        val create = StuckChange(1, MutationEntities.LIST, MutationTypes.CREATE, "Weekly")
        assertFalse(canSkip(problem(SyncProblemKind.REJECTED, change = create)))
    }

    @Test
    fun `refresh says everything is up to date when nothing waits`() {
        assertEquals(R.string.sync_refresh_lists_done, refreshNotice(0, null, allLists = true).id)
        assertEquals(R.string.sync_refresh_list_done, refreshNotice(0, null, allLists = false).id)
    }

    @Test
    fun `refresh says when changes are still waiting`() {
        assertEquals(R.string.sync_refresh_waiting, refreshNotice(2, null, allLists = true).id)
    }

    @Test
    fun `offline with changes waiting says they're kept`() {
        assertEquals(R.string.sync_refresh_offline_waiting, refreshNotice(2, IOException("down"), allLists = false).id)
    }

    @Test
    fun `a failed pull says why`() {
        assertEquals(R.string.error_offline, refreshNotice(0, IOException("down"), allLists = false).id)
        val server = HttpException(Response.error<Any>(500, "".toResponseBody(null)))
        assertEquals(R.string.error_server, refreshNotice(0, server, allLists = true).id)
    }
}
