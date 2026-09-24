# VS Code AI Prompt: Admin Web Dashboard UniSMS Integration

Copy and paste the following prompt into your VS Code AI assistant (or give it to your web developer) to integrate UniSMS into the SabayGala Web Admin Dashboard.

***

**Prompt:**

I need you to migrate our SabayGala Web Admin Dashboard from Semaphore SMS API to **UniSMS**.

### 1. UniSMS API Configuration
- **Endpoint**: `https://unismsapi.com/api`
- **Authentication**: Bearer Token in HTTP Headers
  - `Authorization: Bearer sk_0AyweaY-dVyvcTVOxSWDZVkSj6pEIMml-cXjcaX5hGpI3-puQExhJLPIl5XajLLTkU9svLo4OLBXF__HT5rN3g-2315`
  - `Content-Type: application/json`
  - `Accept: application/json`
- **Sender ID**: `Unisoft`

### 2. Request Body Structure (JSON)
When sending SMS alerts (such as emergency notifications, broadcast alerts, or LGU reports), make a `POST` request to `https://unismsapi.com/api` with the following JSON structure:

```json
{
  "content": "EMERGENCY ALERT: SOS triggered at Tarak Ridge! Please dispatch assistance immediately.",
  "recipient": "+639123456789",
  "sender_id": "Unisoft"
}
```

*(Optional with metadata)*:
```json
{
  "metadata": {
    "template": "emergency_sos",
    "alert_id": "12345"
  },
  "content": "EMERGENCY ALERT...",
  "recipient": "+639123456789",
  "sender_id": "Unisoft"
}
```

### 3. Requirements
1. **Replace Semaphore Endpoint**: Remove all calls to `https://api.semaphore.co/api/v4/messages` and replace them with `https://unismsapi.com/api`.
2. **Update Environment Variables**: Add `UNISMS_API_KEY` and `UNISMS_SENDER_ID` to your environment configuration (`.env`).
3. **Error Handling & Logging**: Ensure proper error handling and logging for failed HTTP responses or network exceptions.
4. **UI Feedback**: Confirm that admin notifications or success toasts show "Responder notified via UniSMS" upon successful API response.
