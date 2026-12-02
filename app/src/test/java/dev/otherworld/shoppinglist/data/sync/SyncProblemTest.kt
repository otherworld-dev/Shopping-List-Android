package dev.otherworld.shoppinglist.data.sync

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLHandshakeException

class SyncProblemTest {

    private fun http(code: Int, body: String = "") =
        HttpException(Response.error<Any>(code, body.toResponseBody("application/json".toMediaType())))

    @Test
    fun `a TLS failure is a secure connection problem, not being offline`() {
        assertEquals(SyncProblemKind.SECURE_CONNECTION, kindOf(SSLHandshakeException("bad cert")))
    }

    @Test
    fun `other network failures are unreachable`() {
        assertEquals(SyncProblemKind.UNREACHABLE, kindOf(SocketTimeoutException("timeout")))
        assertEquals(SyncProblemKind.UNREACHABLE, kindOf(IOException("down")))
    }

    @Test
    fun `server errors and rate limiting are the server's`() {
        assertEquals(SyncProblemKind.SERVER, kindOf(http(500)))
        assertEquals(SyncProblemKind.SERVER, kindOf(http(503)))
        assertEquals(SyncProblemKind.SERVER, kindOf(http(429)))
    }

    @Test
    fun `a 401 means the login is no longer accepted`() {
        assertEquals(SyncProblemKind.SIGNED_OUT, kindOf(http(401)))
    }

    @Test
    fun `other answers are rejections`() {
        assertEquals(SyncProblemKind.REJECTED, kindOf(http(400)))
        assertEquals(SyncProblemKind.REJECTED, kindOf(http(403)))
        assertEquals(SyncProblemKind.REJECTED, kindOf(IllegalStateException("bug")))
    }

    @Test
    fun `the detail carries the status and the controller's message from an OCS body`() {
        val body = """{"ocs":{"meta":{"status":"failure","statuscode":400,"message":""},"data":{"message":"Send either name or text"}}}"""
        assertEquals("HTTP 400: Send either name or text", detailOf(http(400, body)))
    }

    @Test
    fun `the detail is just the status when the body says nothing`() {
        assertEquals("HTTP 500", detailOf(http(500, "<html>oops</html>")))
    }

    @Test
    fun `a network failure's detail names the exception`() {
        assertEquals("SocketTimeoutException: timeout", detailOf(SocketTimeoutException("timeout")))
    }

    @Test
    fun `ocs messages skip empty ones and unescape quotes and slashes`() {
        assertEquals("a \"b\" c/d", ocsMessage("""{"message":"","x":{"message":"a \"b\" c\/d"}}"""))
        assertNull(ocsMessage("""{"message":""}"""))
    }
}
