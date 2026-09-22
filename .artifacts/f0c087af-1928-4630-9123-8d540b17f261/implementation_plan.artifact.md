# Implementation Plan - Fix Android Lint Errors and Warnings

This plan addresses the critical errors and several warnings identified in the recent project inspection, specifically focusing on resource validation, duplicate resources, and layout inflation issues.

## User Review Required

> [!IMPORTANT]
> I will be removing a duplicate string resource and adding missing ones. Please verify if the new string values for the Admin Trail Validation screen match your requirements.

## Proposed Changes

### 1. Resource Fixes (`strings.xml`)
- [MODIFY] [strings.xml](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/res/values/strings.xml)
    - Remove duplicate `desc_post_image` resource.
    - Add missing `admin_trail_validation_title` and `admin_trail_validation_subtitle` resources.

### 2. Layout Resource Validation (`fragment_admin_trails.xml`)
- The errors here are caused by the missing strings in `strings.xml`. Adding them in Step 1 will resolve the "Cannot resolve symbol" errors.

### 3. Layout Inflation Fixes (`MapFragment.kt`)
- [MODIFY] [MapFragment.kt](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/java/com/example/sabaygala/fragments/MapFragment.kt)
    - Replace `null` as the root in `layoutInflater.inflate` calls with `binding.root as? ViewGroup` (passing `attachToRoot = false`) to satisfy the lint warning and ensure proper layout parameter resolution.

### 4. Dependency Updates (`libs.versions.toml`)
- [MODIFY] [libs.versions.toml](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/gradle/libs.versions.toml)
    - Update Android Gradle Plugin (`agp`) from `9.4.0` to `9.4.1`.

## Verification Plan

### Automated Tests
- Run `./gradlew lintDebug` to verify that the "Duplicate definitions" and "Cannot resolve symbol" errors are gone.
- Run `./gradlew assembleDebug` to ensure the project still builds after the AGP update.

### Manual Verification
- Open the Admin Trail Validation screen to ensure the new strings are displayed correctly.
- Verify the Emergency Bottom Sheet and Save Trail Dialog in the Map screen still appear and function as expected.
