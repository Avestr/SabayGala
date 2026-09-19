# SabayGala Safety & Community Improvements Plan

This plan outlines the implementation of enhanced safety features, dynamic data management, and improved LGU/Admin integration for the SabayGala hiking app.

## User Review Required

> [!IMPORTANT]
> **Dynamic Responder Numbers**: We will update `TrailEntity` to store specific LGU contact numbers. Emergency SMS alerts will now automatically route to the correct local authority based on the trail being hiked.

> [!NOTE]
> **Dynamic Gear Shops**: Local hiking gear stores will move from hardcoded lists in the code to a dynamic database in Firebase, allowing LGU administrators to update availability and new stores via the web dashboard.

## Proposed Changes

### Data Layer Enhancements
Grouped by persistence and repository updates.

#### [MODIFY] [TrailEntities.kt](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/java/com/example/sabaygala/data/TrailEntities.kt)
- Add `responderPhone: String = "09707643545"` to `TrailEntity` (defaulting to the main Bataan command center).
- [NEW] Add `GearShopEntity` for local store caching.

#### [MODIFY] [TrailDao.kt](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/java/com/example/sabaygala/data/TrailDao.kt)
- Add CRUD operations for `GearShopEntity`.

#### [MODIFY] [TrailRepository.kt](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/java/com/example/sabaygala/data/TrailRepository.kt)
- Update `syncTrailsFromRemote` to fetch `responderPhone`.
- [NEW] `syncGearShops()` to fetch store data from Firebase `/gear_shops`.

---

### Safety & Navigation Logic

#### [MODIFY] [TrackingService.kt](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/java/com/example/sabaygala/services/TrackingService.kt)
- Update `sendSmsAlert` to use the `responderPhone` associated with the active trail.
- Enhance checkpoint geofencing to ensure real-time "Check-in" updates are sent to the Admin website.

#### [MODIFY] [MapFragment.kt](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/java/com/example/sabaygala/fragments/MapFragment.kt)
- **Safest Path Re-routing**: Add a UI trigger to calculate and display the "Safest Exit Path" using Dijkstra when hazards are detected.
- **Dynamic Gear Shops**: Replace the hardcoded list in `showNearbyGearShops` with data from the `TrailRepository`.
- **Dynamic SOS**: Use the trail's `responderPhone` in `sendEmergencyAlert`.

---

### Verification Plan

### Automated Tests
- **Unit Test**: Verify `DijkstraAlgorithm` correctly weights high-hazard edges and returns the alternative path.
- **Integration Test**: Mock Firebase `/gear_shops` and verify `TrailRepository` correctly populates the Room database.

### Manual Verification
1. **SOS Routing**: Trigger a test SOS on "Tarak Ridge" and verify the SMS queue targeting the Tarak-specific responder number.
2. **Checkpoint Auto-Check**: Use the Emulator Extended Controls to simulate entering a checkpoint radius and verify the "🚩 Checkpoint Reached" notification and Firebase update.
3. **Hazard Re-route**: Mark a trail segment as "Blocked" (Hazard > 50) via Firebase and verify the "Safest Path" button calculates an alternative route on the map.
