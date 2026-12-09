package com.gces.placement.student.core

import android.util.Log
import com.gces.placement.student.data.ApiException
import com.gces.placement.student.data.StudentApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Request
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Live session updates over the server's SSE stream (GET /session/events). When the account changes on
 * the server (password reset by the placement cell, account disabled), the server sends "recheck";
 * the app then calls /auth/me and a 401 signs the student out immediately (no WebSocket exists).
 * The same stream carries "change" signals (applications, jobs, profile, notifications): open screens
 * reload that data at once, so the app stays current without pull-to-refresh.
 * Reconnects 5 s after a drop, like the web's useSessionGuard.
 */
class SessionGuard(private val api: StudentApi, private val scope: CoroutineScope) {

    private var job: Job? = null
    private val sseClient = api.client.http.newBuilder().readTimeout(0, TimeUnit.MILLISECONDS).build()

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            var connectedBefore = false
            while (isActive) {
                val reason = listenOnce {
                    // Signals sent while the stream was down were missed: reload everything once.
                    if (connectedBefore) Topics.emit(Topics.ALL)
                    connectedBefore = true
                }
                if (reason == "recheck") {
                    delay(RECHECK_DELAY_MS)
                    recheck()
                }
                if (!isActive) break
                delay(if (reason == "recheck") 0 else RECONNECT_MS)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    /** Asks the server whether this session is still valid; 401 is turned into a sign-out by ApiClient. */
    suspend fun recheck() {
        try {
            api.me()
        } catch (e: ApiException) {
            Log.i(TAG, "Session check: ${e.status}")
        }
    }

    /** Connects and waits until the stream ends or a "recheck" arrives. Returns "recheck" or "closed". */
    private suspend fun listenOnce(onOpen: () -> Unit): String = suspendCancellableCoroutine { cont ->
        val request = Request.Builder().url(api.client.url("/session/events")).header("Accept", "text/event-stream").build()
        val source = EventSources.createFactory(sseClient).newEventSource(request, object : EventSourceListener() {
            override fun onOpen(eventSource: EventSource, response: Response) {
                onOpen()
            }

            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                if (type == "change") {
                    // "Something you show changed": the screens reload it themselves.
                    Topics.emit(data.trim())
                    return
                }
                if (type == "recheck" || data.contains("recheck")) {
                    eventSource.cancel()
                    if (cont.isActive) cont.resume("recheck")
                }
            }

            override fun onClosed(eventSource: EventSource) {
                if (cont.isActive) cont.resume("closed")
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                if (response?.code == 401) {
                    // The token is no longer accepted: confirm via /auth/me (which signs out on 401).
                    scope.launch { recheck() }
                }
                if (cont.isActive) cont.resume("closed")
            }
        })
        cont.invokeOnCancellation { source.cancel() }
    }

    companion object {
        private const val TAG = "SessionGuard"
        const val RECHECK_DELAY_MS = 1500L
        const val RECONNECT_MS = 5000L
    }
}
