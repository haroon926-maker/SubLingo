# SubLingo

A starter Android + online backend project for YouTube subtitle retrieval and translation.

## Open Android app
Open this folder in Android Studio and allow Gradle sync. The Android UI is a polished starter screen. It currently displays placeholder status messages until connected to a deployed backend.

## Backend
See `backend/README.md`. Run the FastAPI service locally for development.

## Important limitations
This project is **not an unlimited hosted service** and is not yet a production-ready APK. No backend has been deployed by this ZIP. Online translation always depends on a provider and its capacity, terms, and limits. The included backend retries HTTP 429 and transient failures, but cannot eliminate provider limits. Long-form, resumable translation requires a production queue/worker and persistent storage.

## YouTube
Video title/channel/thumbnail use YouTube oEmbed. Transcript retrieval only fetches existing accessible captions; it does not bypass restrictions or generate captions when none exist.
