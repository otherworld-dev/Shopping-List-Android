package dev.otherworld.shoppinglist.data.repo

import dev.otherworld.shoppinglist.data.remote.dto.ScanDto
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

class AwaitScanTest {
    private fun http(code: Int) = HttpException(Response.error<ScanDto>(code, "".toResponseBody()))

    private suspend fun assertFails(fetch: suspend () -> ScanDto) {
        try {
            awaitScan(fetch = fetch)
        } catch (e: ScanFailedException) {
            return
        }
        fail("It should have failed")
    }

    @Test
    fun `waits until the lines are there, through a lost connection and a server error`() = runTest {
        val answers = ArrayDeque<() -> ScanDto>(
            listOf(
                { ScanDto(1, "waiting") },
                { throw IOException() },
                { throw http(502) },
                { ScanDto(1, ScanDto.DONE, listOf("Milk")) },
            ),
        )
        assertEquals(listOf("Milk"), awaitScan { answers.removeFirst()() })
    }

    @Test
    fun `a photo without a list is no lines, not a failure`() = runTest {
        assertEquals(emptyList<String>(), awaitScan { ScanDto(1, ScanDto.DONE) })
    }

    @Test
    fun `fails when the server says so, has forgotten the scan, or never finishes`() = runTest {
        assertFails { ScanDto(1, ScanDto.FAILED) }
        assertFails { throw http(404) }
        assertFails { ScanDto(1, "waiting") }
    }
}
