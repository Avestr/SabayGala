# Real-Time GPX & Firebase Route Synchronization

Synchronize the high-density GPX trail paths parsed in the Android app with the Firebase Realtime Database so that the Android app and the Web Admin Dashboard (`Trail Route Editor`) display identical, real-time trail paths.

## User Review Required

> [!IMPORTANT]
> This plan ensures that seeding the app with local GPX files automatically pushes the exact route coordinates to Firebase (`/trails/{trailId}/route`), resolving the Mount Natib path bug and keeping web and mobile maps in 100% sync.

## Proposed Changes

### [Data & Repository Layer]

#### [MODIFY] [TrailRepository.kt](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/java/com/example/sabaygala/data/TrailRepository.kt)
- Enhance `pushTrailToRemote(trailId)` to format all trail nodes into the exact web-compatible `route` array structure (`latitude`, `longitude`, `altitude`) and push them to `firebaseDb.child("trails").child(trailId).child("route")`.

#### [MODIFY] [TrailDataSeeder.kt](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/java/com/example/sabaygala/data/TrailDataSeeder.kt)
- Ensure that every official trail (`mount_natib`, `tarak_ridge`, etc.) parses its GPX asset correctly and calls `pushTrailToRemote(trailId)` upon seeding, immediately updating Firebase Realtime Database.

## Verification Plan

### Automated Tests
- Run `:app:assembleDebug` and unit tests to verify compilation and database integrity.

### Manual Verification
- Launch the Android app and verify that Mount Natib loads its high-density path correctly on the map.
- Open the Admin Web Dashboard (`Trail Route Editor`) and verify that Mount Natib's path is now fully visible and synced.
