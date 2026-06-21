# Project SabayGala - Finalized Development Roadmap

## Phase 1: Optimization & Cleanup (Completed)
- [x] **Refactor `DijkstraAlgorithm.kt`**: Cleaned up constructor parameters and safety weights.
- [x] **Optimize `KNNMatcher.kt`**: Added weighted features and percentage match logic.
- [x] **Refine `PostWorker.kt`**: Fixed image aspect ratio logic for uploads.

## Phase 2: Critical Safety & Reliability (Completed)
- [x] **High-Density Trail Seeding (`TrailDataSeeder.kt`)**
    - [x] Added intermediate "Safety Waypoints" for Tarak Ridge, Mt. Natib, and Pantingan Peak.
    - [x] Improved Geofencing accuracy with "breadcrumb" nodes.
- [x] **Responder SOS "Red Alert" System**
    - [x] Implemented Responder Dashboard UI and Adapter on Android.
    - [x] Implemented real-time Firebase listeners with audible alarms for SOS.
- [x] **SMS Gateway Robustness (`SmsQueueManager.kt`)**
    - [x] Implemented "Signal-Aware Retry" logic for intermittent Bataan signal coverage.

## Phase 3: Navigation & Offline Resilience (Completed)
- [x] **Hazard Fail-Safe Pathfinding (`DijkstraAlgorithm.kt`)**
    - [x] Updated Dijkstra to return the "Least Dangerous" path if primary routes are blocked.
- [x] **Offline Map Tile Caching (`MapFragment.kt`)**
    - [x] Implemented "Download Route Map" with camera-panning tile priming.
- [x] **Hazard Multiplier Synchronization**
    - [x] Verified `SmsCommandReceiver` updates Room and Firebase correctly for offline command parity.

## Phase 4: Community & Matching Logic (Completed)
- [x] **KNN Profile Normalization (`KNNMatcher.kt`)**
    - [x] Normalized Age, Experience, and Skill values for balanced buddy matching.
- [x] **Real-time Community Hazard Reporting**
    - [x] Hikers can report hazards; markers appear on all active maps.
- [x] **Consensus-Based Hazard Updates**
    - [x] Auto-increase `hazardMultiplier` locally if 3+ hikers report a hazard on the same trail segment.

## Phase 5: LGU Admin & UI Polishing (Completed)
- [x] **LGU Validation Badges**: Distinguish "Official Bataan Trails" in the UI.
- [x] **Notification Data Binding**: Finalized `NotificationsFragment` with type-specific icons and empty states.
- [x] **Trail UI Enhancement**: Add detailed difficulty badges (1/9 to 9/9 scales) and elevation gain labels.
- [x] **Graphical Elevation Profiles**: Implement visual charts in trail details for steepness visualization.
- [x] **Dynamic Hazard Expiration**: Auto-lower `hazardMultiplier` after 48 hours unless re-confirmed.
- [x] **Achievement Badges**: Implement summit-specific badges (e.g., "Tarak Peak Conqueror") via Geofencing.
- [x] **"Zero-State" UI**: Added illustrations for empty Search and Buddy Matching results.
- [ ] **Trail Traffic Heatmaps**: Aggregate `active_hikes` data for Web Admin heatmap visualization.

## Phase 6: Testing & Quality Assurance (Current Focus)
- [x] **Unit Testing**: Validate `DijkstraAlgorithm` fail-safe paths under extreme hazard conditions.
- [x] **Integration Testing**: Verify `SmsQueueManager` buffers and sends correctly during simulated signal loss.
- [x] **Safety Flow UAT**: Perform end-to-end testing of the SOS trigger -> Responder Alert flow.
- [ ] **Performance Profiling**: Analyze battery consumption of `TrackingService` during extended GPS use.
- [ ] **Firebase Rule Security Audit**: Ensure `sos_alerts` and `community_hazards` nodes have correct read/write permissions.

## Phase 7: Final Feature Completeness (Completed)
- [x] **Age Restriction Logic**: Implemented 18+ check during registration (Legal Compliance).
- [x] **Email Verification Flow**: Implemented Firebase email verification check in Login/Signup.
- [x] **Gear Shop Integration**: Connect "Find Gear Store" button to curated local Bataan shop data in MapFragment.
- [x] **Trail Recommendation Engine**: Logic to suggest trails based on user's KNN profile (Skill/Experience).
- [x] **Dashboard Personalization**: Highlight "Saved Trails" for Bataan.
- [x] **Offline Visibility**: Added badges to trail cards to indicate if they are cached for offline use.
