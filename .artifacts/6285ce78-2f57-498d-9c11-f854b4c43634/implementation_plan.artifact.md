# Implementation Plan - Pro Recording Overhaul & Activity Sharing

This plan outlines a complete transformation of the "Record Trail" feature into a professional-grade tracking suite, combined with a "Post-Hike Summary" experience for community sharing.

## User Review Required

> [!IMPORTANT]
> **Foreground Service Overhaul**: To fix "background recording stops", all GPS tracking will move into [TrackingService](class://com.example.sabaygala.services.TrackingService). This requires a persistent notification to prevent Android from killing the process.

> [!WARNING]
> **Accuracy Filtering**: We will strictly reject points with accuracy > 10m to ensure clean data. In dense Bataan forests, this may lead to "Waiting for better signal" messages.

## Proposed Changes

### 1. Data Layer & Logic

#### [MODIFY] [TrailEntities.kt](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/java/com/example/sabaygala/data/TrailEntities.kt)
- Update `TrailEntity` and add `PendingTrail` to support:
    - Path data: `pathRaw` (List<LatLng>) and `pathSmoothed` (List<LatLng>).
    - Elevation metrics: `elevationGain`, `elevationLoss`, `minAlt`, `maxAlt`.
    - Waypoints with `type` (sharp_turn, elevation_change, manual).
    - Detailed metadata: `surfaceType`, `hazards`, `waterAccess`, `bestSeason`.

#### [NEW] [TrailMathUtils.kt](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/java/com/example/sabaygala/algorithms/TrailMathUtils.kt)
- Implement **Douglas-Peucker Algorithm** for path smoothing.
- Implement Distance filtering (remove points < 5m apart).

---

### 2. Service & Background Recording

#### [MODIFY] [TrackingService.kt](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/java/com/example/sabaygala/services/TrackingService.kt)
- Switch to **FusedLocationProvider** for better accuracy and battery usage.
- Implement **Accuracy Filtering** (discard points > 10m).
- Implement **Elevation Engine**: Calculate real-time cumulative gain/loss.
- Implement **Waypoint Intelligence**:
    - Auto-detect sharp turns (>30°).
    - Auto-detect significant elevation changes (>50m).
- Update Notification: Show live distance and time in the status bar.

---

### 3. User Interface Overhaul

#### [MODIFY] [fragment_map.xml](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/res/layout/fragment_map.xml)
- **GPS Status Panel**: Show accuracy (±Xm) with color coding (Green/Yellow/Red).
- **Signal Indicator**: 4-bar signal icon based on accuracy.
- **Recording Dashboard**: Live display of DIST, GAIN, TIME, and detected waypoints.
- **Accuracy Halo**: A circular overlay on the map showing the current GPS error radius.

#### [NEW] [dialog_hike_summary.xml](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/res/layout/dialog_hike_summary.xml)
- Form to edit Trail Name, Surface, Hazards, and Sharing visibility.
- Summary of final stats (Total distance, Avg speed, Elevation gain).

---

### 4. Admin Validation Workflow

#### [NEW] [AdminTrailValidationWorker.kt](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/java/com/example/sabaygala/workers/AdminTrailValidationWorker.kt)
- Logic to auto-push newly recorded trails to `/pending_trails/` in Firebase.
- Structure data for the Web Admin dashboard to review and approve.

---

## Verification Plan

### Automated Tests
- **Smoothing Verification**: Test `DouglasPeucker` against a jagged GPS dataset.
- **Elevation Logic**: Unit test `calculateGainLoss` with a sequence of known altitudes.

### Manual Verification
- Start recording and verify the "Accuracy Halo" appears.
- Minimize the app and check if the foreground notification continues updating distance.
- Complete the recording and verify the metadata dialog appears and correctly saves a "Pending" trail to Firebase.
