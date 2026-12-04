# Student app (Android)

Native Kotlin / Jetpack Compose version of the student portal. It talks to the same backend as the
website (`/api`), with the same student accounts. Faculty and admins keep using the website.

- Package: `com.gces.placement.student` · minSdk 26 (Android 8) · targetSdk 35
- Kotlin 2.0, Compose (Material 3), OkHttp + SSE, kotlinx.serialization, Coil, Firebase Messaging

## What it covers

Everything in the student portal: sign in, first-login setup, forgot / reset password (the website's
reset links open in the app), dashboard, job drives (search, filters, details, eligibility, bookmarks,
share, apply), applications (tabs, search, timeline, withdraw), notifications (filters, read / unread,
dismiss, mark all read), profile (every section, file uploads, draft, submit, withdraw, discard,
open-to-opportunities, change password), add project, and profile verification with history and diffs.

Real-time:
- **Session**: the app listens to `/session/events` (SSE), like the website. A password change, a
  deactivation or a sign-out elsewhere signs the app out within seconds.
- **Unread count**: polled every 30 s while the app is open.
- **Push (FCM)**: new drives, application updates, verification decisions and every other student
  notification, also when the app is closed. Tapping one opens the right screen.

Notifications are required: the app stays on the "Turn on notifications" screen until they are
allowed, and goes back to it if they are switched off later.

## Build

Needs JDK 17+ and the Android SDK (platform 35). `local.properties` (not committed):

```properties
sdk.dir=C:/Users/<you>/Android/sdk
# optional
api.debug=http://10.0.2.2:8080/api                          # debug builds (10.0.2.2 = your PC from the emulator)
api.release=https://placement-cell-api-bj9i.onrender.com/api  # release builds (this is the default)
web.host=placement-cell-sandbox.vercel.app                  # host of the website's reset-password links
# release signing (without it, release builds are signed with the debug key)
release.storeFile=C:/keys/student-app.jks
release.storePassword=...
release.keyAlias=student
release.keyPassword=...
```

```bash
cd mobile
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # app/build/outputs/apk/release/app-release.apk (talks to Render)
./gradlew testDebugUnitTest    # unit tests
```

Testing against a local backend on a phone or emulator without network: `adb reverse tcp:8080 tcp:8080`
and `api.debug=http://localhost:8080/api`.

## Push notifications (Firebase)

The app builds and works without Firebase; push is simply off. To switch it on:

1. In the [Firebase console](https://console.firebase.google.com) create a project (Analytics not needed).
2. **Add app → Android**, package name `com.gces.placement.student`. Download `google-services.json`
   and put it at `mobile/app/google-services.json` (git-ignored). Rebuild the app.
3. **Project settings → Service accounts → Generate new private key**. On Render, add the environment
   variable `FIREBASE_SERVICE_ACCOUNT_JSON` to the backend with the whole JSON file as its value
   (or the file base64-encoded). Redeploy. Keep this key secret; never commit it.

After signing in, the app registers its device token with `POST /api/student/devices`; signing out
removes it. The backend sends a push for every notification it stores for a student (channel
`placement_updates`), and deletes tokens that Firebase reports as no longer valid.

## Backend additions used by the app

Additive only, nothing existing changed for the website:
- table `device_tokens` (created automatically at startup)
- `POST /api/student/devices` and `POST /api/student/devices/unregister` (students only)
- `PushNotificationService`, called by `NotificationDispatcher` after a notification is stored; off
  unless `FIREBASE_SERVICE_ACCOUNT_JSON` is set
