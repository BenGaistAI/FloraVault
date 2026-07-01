# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Build & Run Commands

Run all commands from the project root (`FloraVault/`). On Windows, use `gradlew.bat`; on Linux/Mac, use `./gradlew`.

```bash
# Build debug APK
./gradlew assembleDebug

# Build release APK
./gradlew assembleRelease

# Install and run on connected device/emulator
./gradlew installDebug

# Run unit tests
./gradlew test

# Run a single unit test class
./gradlew :app:testDebugUnitTest --tests "com.example.floravault.ExampleUnitTest"

# Run instrumented (on-device) tests
./gradlew connectedAndroidTest

# Lint
./gradlew lint

# Clean build outputs
./gradlew clean
```

## Architecture & Stack

This is a **new Android project** (scaffolded, not yet implemented). The current state is the default Android Studio template with a single empty activity.

- **Language:** Kotlin 2.0.21
- **Min SDK:** 24 (Android 7.0) | **Target/Compile SDK:** 36
- **UI:** XML layouts with `ConstraintLayout` (not Jetpack Compose)
- **Theme:** Material3 `DayNight.NoActionBar` with edge-to-edge display
- **Build system:** Gradle 8.13 with Kotlin DSL (`.gradle.kts`) and version catalog (`gradle/libs.versions.toml`)

### Module structure

Single-module project:
- `app/` — the only module; `com.example.floravault` package
- All dependency versions are declared in `gradle/libs.versions.toml` and referenced via `libs.*` aliases in build files

### Current dependencies

| Alias | Library |
|-------|---------|
| `androidx.core.ktx` | Core KTX extensions |
| `androidx.appcompat` | AppCompat |
| `material` | Material Components 1.13 |
| `androidx.activity` | Activity KTX |
| `androidx.constraintlayout` | ConstraintLayout |
| `junit` / `androidx.junit` | Unit & instrumented test runners |
| `androidx.espresso.core` | UI test framework |

## Key Files

- `app/src/main/java/com/example/floravault/MainActivity.kt` — sole entry-point activity
- `app/src/main/res/layout/activity_main.xml` — main screen layout
- `app/src/main/AndroidManifest.xml` — app manifest (single activity, no permissions declared yet)
- `gradle/libs.versions.toml` — centralized version catalog; add all new dependencies here

---

## Project: FloraVault

A plant companion app for Android. Users can identify plants via camera, manage a personal plant collection, detect diseases, get AI care recommendations, find nearby stores, and get plant recommendations for their spaces.

## Architecture

- **Pattern:** MVVM — ViewModels own all business logic; Fragments and Activities are display-only
- **Navigation:** Single-Activity with two-tier navigation:
  - **Tier 1 (main tabs):** `MainPagerFragment` hosts a `ViewPager2` with 3 tabs — Marketplace (0), Garden/HomeFragment (1), Profile/SettingsFragment (2). This fragment is the post-auth `NavController` destination (`mainPagerFragment`). Tab state is synced via `TabViewModel` (activity-scoped).
  - **Tier 2 (sub-screens):** All detail/feature screens (PlantProfile, Scanner, DiseaseDetector, etc.) are standard `NavController` destinations pushed on top of `mainPagerFragment`. Fragments inside the ViewPager2 navigate using destination IDs (e.g., `R.id.plantProfileFragment`) NOT action IDs, because the NavController's current destination is `mainPagerFragment`, not `homeFragment`.
  - Bottom nav (Marketplace / Garden / Profile) stays in `activity_main.xml` and is synced with ViewPager2 via `TabViewModel`. It is hidden whenever the NavController leaves `mainPagerFragment`.
- **Local DB:** Room (entities + DAOs); accessed only through the Repository layer
- **Auth:** Firebase Authentication — Email/password and Google Sign-In
- **Backend:** Firebase Realtime Database
- **AI:** Gemini API — care recommendations and Space Analyzer (Vision)
- **Plant ID:** PlantNet API
- **Disease Detection:** TFLite model trained on PlantVillage dataset
- **Location:** Google Places API
- **Networking:** Retrofit + OkHttp for all network calls
- **Image loading:** Glide
- **UI binding:** ViewBinding enabled — never use `findViewById`

## Code Conventions

- Kotlin throughout; all UI in XML layouts (no Jetpack Compose)
- Material3 components throughout
- Repository pattern sits between ViewModels and all data sources (Room DAOs, Firebase, REST APIs)
- Business logic belongs in ViewModels or the Repository layer — never in Fragments or Activities
- All new dependencies go in `gradle/libs.versions.toml` with a `libs.*` alias

## App Screens

| # | Screen | Key integration |
|---|--------|----------------|
| 1 | Splash / Onboarding | — |
| 2 | Login / Register | Firebase Auth, Google Sign-In |
| 3 | Home – My Garden | Room DB, plant collection grid |
| 4 | Plant Scanner | Camera, PlantNet API |
| 5 | Plant Profile | Room DB, care log, reminders |
| 6 | Disease Detector | Camera, TFLite (PlantVillage) |
| 7 | Explore | PlantNet API / local data |
| 8 | Space Analyzer | Camera, Gemini Vision API |
| 9 | Find Nearby Stores | Google Places API |
| 10 | Settings / Profile | Firebase Auth |
