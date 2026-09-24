# VS Code AI Prompt: Admin Web Dashboard Semaphore SMS Integration

Copy and paste the following prompt into your VS Code AI assistant (or give it to your web developer) to implement the Semaphore SMS notification feature in the web admin dashboard consistently with the Android app.

***

```markdown
I need you to integrate the Semaphore SMS API (v4) into our SabayGala Web Admin Dashboard. When an admin clicks "RESPOND" on an active SOS alert in the Live Monitor and assigns a responder, the system must automatically send an SMS notification to that assigned responder's phone number using the Semaphore API.

### 1. Semaphore API Configuration
- **Endpoint**: `POST https://api.semaphore.co/api/v4/messages`
- **API Key**: `e6b70256ce31cddd88ff747dec3aafa5`
- **Parameters (Form-URL-Encoded or JSON)**:
  - `apikey`: `e6b70256ce31cddd88ff747dec3aafa5`
  - `number`: The assigned responder's phone number (e.g. formatted without leading '+' or 0 if needed, exactly as stored in Firebase under `/responders`)
  - `message`: The notification body (see format below)
  - **Important**: Do NOT include `sendername` in the request yet, because our custom Sender ID ("SabayGala") is still pending approval. Omitting `sendername` ensures Semaphore uses its default system sender and delivers successfully immediately using our credits.

### 2. Message Format (Consistent with Android App)
The SMS message sent to the responder should be formatted as:
```text
🚨 SABAYGALA ADMIN DISPATCH!
Hiker: [Hiker Name]
Issue: [SOS Type / Emergency]
Assigned Responder: [Responder Name]
Location: https://maps.google.com/?q=[Latitude],[Longitude]
```

### 3. Implementation Workflow in Web Admin
1. When the admin opens the Emergency Response modal, selects a responder, and clicks **RESPOND**:
   - Fetch the assigned responder's phone number from Firebase Realtime Database (`/responders/{responderId}/phoneNumber`).
   - Construct the SMS notification text.
   - Make a `POST` request to `https://api.semaphore.co/api/v4/messages` with `apikey`, `number`, and `message`.
   - Update the SOS alert status in Firebase (`/sos_alerts/{userId}/status` to `"RESPONDING"` or `"ASSIGNED"`).
   - Show a success notification in the web admin UI ("Responder notified via SMS").
```
