# Add androidx.concurrent:concurrent-futures-ktx dependency

The goal is to correctly add the `androidx.concurrent:concurrent-futures-ktx` dependency to the project using the Version Catalog (`libs.versions.toml`) to ensure it resolves successfully during Gradle sync.

## Proposed Changes

### [Component Name] Build Configuration

#### [MODIFY] [libs.versions.toml](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/gradle/libs.versions.toml)
- Add `androidxConcurrent = "1.3.0"` to the `[versions]` section.
- Add `androidx-concurrent-futures-ktx = { group = "androidx.concurrent", name = "concurrent-futures-ktx", version.ref = "androidxConcurrent" }` to the `[libraries]` section.

#### [MODIFY] [build.gradle.kts](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/build.gradle.kts)
- Add `implementation(libs.androidx.concurrent.futures.ktx)` to the `dependencies` block.

## Verification Plan

### Automated Tests
- Run `gradle sync` to verify that the dependency resolves correctly.
- Run `.\gradlew app:assembleDebug` to ensure the project builds with the new dependency.
