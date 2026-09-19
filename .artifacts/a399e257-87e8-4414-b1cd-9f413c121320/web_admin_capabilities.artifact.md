# SabayGala: Admin & LGU Web Dashboard Capabilities

Based on the core engine of the SabayGala mobile app, the administrative website should serve as the "Command Center" for hiking safety in Bataan. Below are the recommended modules and features that should be reflected on the website.

## 1. Real-Time Hiker Monitoring System
This is the primary dashboard for LGU safety officers to monitor active expeditions.
- **Live Tracking Map**: A centralized MapBox/Google Maps view showing all active hikers as individual markers.
- **Hiker Status Sidebar**:
    - **Progress Tracking**: Real-time display of completion percentage (calculated by `TrackingService`).
    - **Checkpoint Logs**: Automated logs of when hikers pass specific nodes (synced via `GeofenceBroadcastReceiver`).
    - **Deviation Alerts**: Visual warnings when a hiker moves >50m off the approved trail path.
- **Active Filter**: Filter by specific mountains (e.g., Tarak, Natib) to see which rangers are responsible for which group.

## 2. Emergency Response Center (Red Alert)
Handles all SOS and Medical triggers from the mobile app.
- **SOS Notification Center**: Immediate pop-up and audible alarm when a hiker triggers an SOS.
- **Responder Dispatch**:
    - Displays the hiker's exact GPS coordinates and a "Navigate" link for rescue teams.
    - Status management: "Pending" → "Responding" → "Resolved".
- **SMS Gateway Log**: Monitor the status of emergency SMS sent to local responders.

## 3. Trail & Hazard Management (The "Graph" Editor)
Allows the LGU to maintain the safety weights used by the app's `DijkstraAlgorithm`.
- **Trail Validator**: Approve or "De-list" trails created by users to maintain the "LGU Validated" badge.
- **Hazard Multiplier Control**:
    - Select specific segments (Edges) of a trail and apply a "Hazard Multiplier".
    - **Closure Logic**: Setting a multiplier >50 will trigger the app to re-route hikers via the "Safest Path" feature.
    - **Expiration Timer**: Set hazards to auto-expire (e.g., after a storm passes).
- **Node Management**: Add new checkpoints or water sources as nodes on the map.

## 4. dynamic Resource Management
Managing the information that syncs to the hiker's "Gear" and "Info" sections.
- **Gear Shop CMS**:
    - Add/Edit local Bataan gear shops.
    - Update inventory lists (e.g., "Tents currently unavailable at Basecamp Bataan").
    - Manage coordinates for the `GearShopEntity` sync.
- **LGU Contact Registry**:
    - Map specific phone numbers to specific trails (e.g., Ranger Station A for Mt. Natib).
    - This updates the `responderPhone` field in the app.

## 5. Community & Analytics
- **Hazard Consensus**: Review community-reported hazards. If 3+ hikers report a fallen tree, the Admin can "Confirm" it to apply it to everyone's map.
- **Trail Heatmaps**: Identify high-traffic areas to predict trail wear and tear or potential overcrowding.
- **Safety Reports**: Exportable data on emergency response times and hiker completion rates.

## Suggested Technical Architecture
- **Frontend**: React.js or Vue.js for the real-time UI.
- **Database**: Firebase Realtime Database (to match the app's real-time sync).
- **Maps**: Mapbox GL JS (better for custom trail overlays and path drawing).
- **Communication**: Integration with a service like Twilio or Semaphore to bridge web alerts to responder phones.
