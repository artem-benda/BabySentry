# Repository Guidelines

## Project Structure & Module Organization

BabySentry uses Kotlin Multiplatform and Compose Multiplatform for Android, iOS, and desktop JVM.

- Put shared UI and logic in `shared/src/commonMain/kotlin/com/bendaai/babysentry/`. Start with `App.kt` for the shared UI. Place shared assets in `shared/src/commonMain/composeResources/`.
- Keep platform APIs in `shared/src/androidMain/`, `iosMain/`, or `jvmMain/`. Follow the `expect` declaration in `Platform.kt` and its `actual` implementations, such as `Platform.android.kt`.
- Android starts in `androidApp/src/main/kotlin/` at `MainActivity.kt`. Android resources live in `androidApp/src/main/res/`. Desktop starts in `desktopApp/src/main/kotlin/` at `main.kt`. Keep SwiftUI code in `iosApp/iosApp/`.

## Build, Test, and Development Commands

Run the Gradle wrapper from the repository root.

- `./gradlew :androidApp:assembleDebug` builds the debug APK. Use Android Studio to launch it on a device or emulator.
- `./gradlew :desktopApp:run` launches the desktop app. Use `./gradlew :desktopApp:hotRun --auto` for hot reload.
- `./gradlew :androidApp:lintDebug` runs Android Lint on the debug variant.

On macOS, open `iosApp/iosApp.xcodeproj` in Xcode and run the iOS app on a simulator or device.

## Coding Style & Naming Conventions

Follow the official Kotlin style configured in `gradle.properties`. Use four-space indentation, PascalCase for types and UI composables, and camelCase for other functions and properties. Use the IDE’s Kotlin formatter before submitting changes.

## Testing Guidelines

Use `kotlin.test` with `@Test` and descriptive camelCase method names. End test class names with `Test`. Put portable tests in `shared/src/commonTest/kotlin/` and platform-specific tests in the corresponding source set.

| Source set | Command |
| --- | --- |
| `androidHostTest` | `./gradlew :shared:testAndroidHostTest` |
| `jvmTest` | `./gradlew :shared:jvmTest` |
| `iosTest` | `./gradlew :shared:iosSimulatorArm64Test` on Apple silicon |

Run affected targets and add regression tests for bug fixes. No coverage threshold is configured.

## Commits & Pull Requests

Git history was unavailable in this checkout. As a suggested convention, use short imperative subjects such as `Add desktop greeting tests`.

Describe the change, list affected platforms and test results, and link related issues. Include screenshots for visible UI changes.
