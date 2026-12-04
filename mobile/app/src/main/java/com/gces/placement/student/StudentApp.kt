package com.gces.placement.student

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.gces.placement.student.core.LocalPrefs
import com.gces.placement.student.core.SessionStore
import com.gces.placement.student.data.ApiClient
import com.gces.placement.student.data.StudentApi
import com.gces.placement.student.push.Push

/** Holds the app-wide singletons (session, API client, local prefs). */
class StudentApp : Application(), ImageLoaderFactory {

    lateinit var session: SessionStore
        private set
    lateinit var api: StudentApi
        private set
    lateinit var prefs: LocalPrefs
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        session = SessionStore(this)
        prefs = LocalPrefs(this)
        api = StudentApi(ApiClient(BuildConfig.API_BASE_URL) { session.token() })
        Push.createChannel(this)
    }

    /** Coil shares the API's OkHttp client, so protected images (/api/files/...) carry the bearer token. */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient(api.client.http)
        .crossfade(true)
        .build()

    companion object {
        lateinit var instance: StudentApp
            private set
    }
}
