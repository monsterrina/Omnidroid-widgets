# OmniWidgets — stable V1.2.1 integration

All widget-owned Kotlin code and Android resources are in this directory.
The application module includes them in its main source set so they share
Omnidroid's database, cover cache, game launcher, and WorkManager. This is
not a separate APK or a separate Gradle module; no duplicated catalogue.

## Upstream integration points

- `omnidroid-app/build.gradle.kts`: widget Kotlin/resource roots; `.widgets` debug application ID and app name.
- `omnidroid-app/src/main/AndroidManifest.xml`: two widget providers, game activity, grid service, refresh receiver, internal installation.
- `BaseGameActivity.kt`: `HomeWidgetRefresh.recordLaunch` on game start.
- `GameSessionCoordinator.kt`, `GameLaunchTaskHandler.kt`: timestamp-only history update and refresh on game end.
- `ArtworkEnrichmentWork.kt`, `LibraryIndexWork.kt`: refresh after enrichment/indexing.
- `retrograde-app-shared/.../GameDao.kt`: `markPlayed`, updates only lastPlayedAt.

Keep these integration points when merging upstream changes. Do not copy
the entire old official file over a newer upstream file.

The cover search and selection behavior is upstream's original behavior;
none of the V1.3 cover search experiments is included.

Build with the manually dispatched `Build Omnidroid Widgets` workflow.
Never add a private signing key or its password to the repository.
