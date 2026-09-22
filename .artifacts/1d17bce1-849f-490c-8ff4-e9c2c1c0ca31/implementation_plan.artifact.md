# High-Density Trail Path Seeding (GPX Integration)

This plan outlines the process of replacing the current "messy" trail paths with high-resolution data from the uploaded GPX files. This will ensure smooth, accurate trail lines on the map that follow actual terrain.

## Proposed Changes

### [Component] Algorithms & Utilities

#### [MODIFY] [GpxParser.kt](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/java/com/example/sabaygala/algorithms/GpxParser.kt)
- Ensure the parser is robust and handles `<rtept>` (Route Points) which is used in the provided files.
- Add error handling for malformed files.

---

### [Component] Data Layer

#### [MODIFY] [TrailDataSeeder.kt](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/java/com/example/sabaygala/data/TrailDataSeeder.kt)
- Update the seeder logic to:
    1. Load GPX files from the `assets/gpx/` folder.
    2. Parse the high-density points.
    3. Apply the **Douglas-Peucker smoothing algorithm** (via `TrailMathUtils`) to reduce point count (e.g., to ~200-300 points per trail) while maintaining accuracy. This keeps map rendering fast.
    4. Automatically assign `sequenceIndex` to each point to prevent "zigzagging" or lines going nowhere.
    5. Clear the existing low-density trails and re-insert the high-fidelity ones.

---

### [Component] Fragments

#### [MODIFY] [MapFragment.kt](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/java/com/example/sabaygala/fragments/MapFragment.kt)
- Ensure that when a trail is loaded, it correctly displays the high-density polyline.
- Optimize marker display: Only show markers for points that are explicitly named in the GPX or marked as checkpoints to avoid cluttering the map with too many pins.

## Verification Plan

### Automated Tests
- I will verify the GPX files are readable and contain the expected number of points.

### Manual Verification
- Deploy the app and select each trail (Tarak, Samat, etc.) to verify the lines are smooth and follow the actual mountains in Bataan.
- Verify that the camera zooms to the correct bounds of the high-fidelity path.
- Check the community feed to ensure existing posts aren't broken by the ID changes (I will keep the trail IDs consistent: `tarak_ridge`, `mount_natib`, etc.).
