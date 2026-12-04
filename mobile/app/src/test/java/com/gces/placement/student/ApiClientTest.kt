package com.gces.placement.student

import com.gces.placement.student.core.AppEvent
import com.gces.placement.student.core.AppEvents
import com.gces.placement.student.data.ApiClient
import com.gces.placement.student.data.ApiException
import com.gces.placement.student.data.JobSummary
import com.gces.placement.student.data.PageData
import com.gces.placement.student.data.StudentApi
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class ApiClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: ApiClient
    private lateinit var api: StudentApi
    private var token: String? = "jwt-123"

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
        client = ApiClient(server.url("/api").toString()) { token }
        api = StudentApi(client)
    }

    @After fun tearDown() = server.shutdown()

    private fun json(code: Int, body: String) = MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    private fun expectError(block: suspend () -> Unit): ApiException = runBlocking {
        try { block(); fail("expected ApiException"); throw IllegalStateException() } catch (e: ApiException) { e }
    }

    @Test fun unwrapsEnvelopeAndSendsBearer() = runBlocking {
        server.enqueue(json(200, """{"success":true,"message":"ok","data":{"content":[{"id":5,"jobRole":"SDE","pageable":{}}],"totalPages":1,"number":0,"sort":{}}}"""))
        val page: PageData<JobSummary> = api.jobsPage(0, 6)
        assertEquals("SDE", page.content.single().jobRole)
        val req = server.takeRequest()
        assertEquals("/api/jobs?page=0&size=6", req.path)
        assertEquals("Bearer jwt-123", req.getHeader("Authorization"))
    }

    @Test fun loginSendsNoToken() = runBlocking {
        server.enqueue(json(200, """{"success":true,"data":{"token":"t","userId":1,"role":"STUDENT","setupRequired":true}}"""))
        val auth = api.login(" 21cs001 ", "pw")
        assertTrue(auth.setupRequired)
        val req = server.takeRequest()
        assertNull(req.getHeader("Authorization"))
        assertTrue(req.body.readUtf8().contains("\"registerNumber\":\"21CS001\""))
    }

    @Test fun successFalseOn200IsAnError() {
        server.enqueue(json(200, """{"success":false,"message":"Nope","data":null}"""))
        assertEquals("Nope", expectError { api.dashboard() }.message)
    }

    @Test fun validationErrorsAreJoined() {
        server.enqueue(json(400, """{"success":false,"message":"Validation failed","data":{"data.personal.phone":"Phone number format is invalid","consentAccepted":"Consent is required"}}"""))
        val e = expectError { api.dashboard() }
        assertEquals("Phone number format is invalid. Consent is required", e.message)
        assertEquals(2, e.fieldErrors.size)
    }

    @Test fun unsafeServerMessagesAreHidden() {
        server.enqueue(json(400, """{"success":false,"message":"org.hibernate.exception.SQLGrammarException: boom"}"""))
        assertEquals("Invalid request. Please check the entered information.", expectError { api.dashboard() }.message)
        server.enqueue(json(503, """{"success":false,"message":"down"}"""))
        assertEquals("A server error occurred. Please try again later.", expectError { api.dashboard() }.message)
        server.enqueue(json(429, """{"success":false,"message":"slow down"}"""))
        assertEquals("Too many requests. Please wait a moment and try again.", expectError { api.dashboard() }.message)
    }

    @Test fun loginFailureDoesNotEndSession() = runBlocking {
        val event = async(start = CoroutineStart.UNDISPATCHED) { withTimeoutOrNull(500) { AppEvents.events.first { it == AppEvent.Unauthorized } } }
        server.enqueue(json(401, """{"success":false,"message":"Invalid register number or password"}"""))
        assertEquals("Invalid register number or password", expectError { api.login("X", "y") }.message)
        assertNull(event.await())
    }

    @Test fun unauthorizedElsewhereEndsSession() = runBlocking {
        val event = async(start = CoroutineStart.UNDISPATCHED) { withTimeoutOrNull(2000) { AppEvents.events.first { it == AppEvent.Unauthorized } } }
        server.enqueue(json(401, """{"success":false,"message":"Unauthorized: Authentication is required to access this resource"}"""))
        expectError { api.dashboard() }
        assertEquals(AppEvent.Unauthorized, event.await())
    }

    @Test fun setupRequiredIsSignalled() = runBlocking {
        val event = async(start = CoroutineStart.UNDISPATCHED) { withTimeoutOrNull(2000) { AppEvents.events.first { it == AppEvent.SetupRequired } } }
        server.enqueue(json(403, """{"success":false,"code":"PASSWORD_CHANGE_REQUIRED","message":"You must change your password and complete your profile before continuing."}"""))
        val e = expectError { api.dashboard() }
        assertEquals("PASSWORD_CHANGE_REQUIRED", e.code)
        assertEquals(AppEvent.SetupRequired, event.await())
    }

    @Test fun getIsRetriedOnceAfterNetworkFailure() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        server.enqueue(json(200, """{"success":true,"data":3}"""))
        assertEquals(3L, api.unreadCount())
        assertEquals(2, server.requestCount)
    }

    @Test fun postIsNotRetried() {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        val e = expectError { api.withdraw(9) }
        assertEquals(0, e.status)
        assertEquals(1, server.requestCount)
    }

    @Test fun deviceRegistrationBody() = runBlocking {
        server.enqueue(json(200, """{"success":true,"message":"Device registered","data":null}"""))
        api.registerDevice("fcm:abc_123")
        val body = server.takeRequest().body.readUtf8()
        assertTrue(body.contains("\"token\":\"fcm:abc_123\""))
        assertTrue(body.contains("\"platform\":\"ANDROID\""))
    }

    @Test fun fileUrlsAreJoinedWithoutDoubleApi() {
        assertEquals(server.url("/api/files/view/logos/a.png").toString(), client.url("/api/files/view/logos/a.png"))
        assertEquals("https://res.cloudinary.com/x.png", client.url("https://res.cloudinary.com/x.png"))
        assertTrue(client.isOwnHost(client.url("/api/files/x")))
        assertFalse(client.isOwnHost("https://res.cloudinary.com/x.png"))
    }

    @Test fun tokenIsNotSentToOtherHosts() = runBlocking {
        val other = MockWebServer().apply { start() }
        try {
            other.enqueue(MockResponse().setBody("x"))
            // Same host name (localhost) would match; use 127.0.0.1 vs localhost to make the hosts differ.
            val url = other.url("/x").newBuilder().host(if (server.hostName == "localhost") "127.0.0.1" else "localhost").build()
            client.http.newCall(okhttp3.Request.Builder().url(url).build()).execute().close()
            assertNull(other.takeRequest().getHeader("Authorization"))
        } finally { other.shutdown() }
    }
}
