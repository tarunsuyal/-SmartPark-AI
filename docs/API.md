# SmartPark REST guide

Use the same origin as the app, http://localhost:3000 for Compose or http://localhost:5173 for Vite. All paths below start with /api. Keep the JSESSIONID cookie in your client. Fetch GET /api/auth/csrf and use its token field as the X-CSRF-TOKEN header on POST, PATCH and PUT, including login, registration and logout. Fetch a new token after logout. Use application/json except for media uploads. Keep role checks on the server.

## Authentication and account

| Verb and path | Input or use |
| --- | --- |
| GET /auth/csrf | Start a session and obtain the CSRF token |
| POST /auth/register | name, email, password of 8–72 characters and at most 72 UTF-8 bytes |
| POST /auth/login | email, password |
| POST /auth/logout | Clear the session |
| GET /profile | Current id, name, email and role |
| PATCH /profile | name |
| GET /vehicles | Vehicles visible to the current user |
| POST /vehicles | plate and category, one of CAR, TRUCK or MOTORCYCLE |

## Signed-in parking operations

| Verb and path | Input or use |
| --- | --- |
| GET /parking/locations | Location IDs and names |
| GET /parking/floors?locationId=1 | Floor IDs at the facility |
| GET /parking/status?locationId=1 | Counts and occupancy percentage |
| GET /parking/slots?locationId=1 | Slots by floor and code |
| POST /parking/entry | locationId, vehicleId and fresh requestKey UUID |
| POST /parking/exit | ticketCode UUID, requestKey UUID and optional simulateFailure boolean |
| GET /parking/history?active=false&page=0&search= | 50 rows per page, newest first. Search by plate, code or slot. |

Example entry for vehicle 1 in location 1. Replace the IDs and generate a new key for your request.

```json
{"locationId":1,"vehicleId":1,"requestKey":"418929b0-edf7-47e1-8b6a-c0066f524ef9"}
```

The response includes ticket_code, entered_at, location, label, code and hourly_rate. Use the returned ticket_code for ticketCode in this exit example.

```json
{"ticketCode":"5fa4f99d-58fc-4967-bb6e-220b341d482a","requestKey":"765990c5-5f21-4734-b849-f14571a0f861","simulateFailure":false}
```

A 200 payment response may represent a simulated decline. Read status, amount, duration_seconds and exited_at. Reuse a key for a network retry of the same request. Use a fresh key for a different payment attempt.

## Administrator only

| Verb and path | Input or use |
| --- | --- |
| GET /admin/dashboard?locationId=1 | Capacity, ticket counts, daily entries and revenue grouped by entry date, peak hours and camera totals |
| POST /admin/locations | name, address |
| POST /admin/floors | locationId, level, label |
| POST /admin/slots | floorId, code, category of MOTORCYCLE, COMPACT or LARGE |
| PATCH /admin/slots/1 | status of AVAILABLE, OCCUPIED, RESERVED or OUT_OF_SERVICE |
| GET /ai/health | Vision service reachability and weights status |
| GET /ai/cameras?locationId=1 | Camera list |
| POST /ai/cameras | floorId, code |
| GET /ai/cameras/1/regions | Current calibration |
| PUT /ai/cameras/1/regions | Replace the layout with the full array of slotId and polygon pairs |
| POST /ai/vehicle-detection | Multipart file, cameraId, capturedAt as a UTC instant. Returns a base64 JPEG preview, samples, detectedVehicles, totalVehicles in the last frame and runId |
| POST /ai/occupancy-update | runId for an existing, recent video analysis |
| GET /ai/detection-history?cameraId=1 | Last 30 runs |
| GET /ai/model-performance | Measured validation and test errors plus the training source |
| POST /ai/predictions?locationId=1 | Request and record a one-hour forecast |
| GET /ai/predictions?locationId=1 | Latest 60 forecasts and actuals when available |
| GET /ai/snapshots?locationId=1&days=28 | Reconstruct local hourly occupancy for 1–180 days |

Example polygon payload for a hypothetical slot. Draw the actual polygons on your own frame instead of using these arbitrary coordinates.

```json
[{"slotId":1,"polygon":[[0.1,0.1],[0.35,0.1],[0.35,0.7],[0.1,0.7]]}]
```

A normalized x of 0.1 means 10% of image width from the left. A normalized y of 0.7 means 70% down from the top. Each camera has its own calibration version.

## Status handling

Expect 200 for reads and payment decisions, 201 for created vehicles and tickets, and 204 for logout or a manual slot change. Common errors include 400 for invalid fields, 401 for no session, 403 for role, ownership or CSRF failure, 404 for a missing or consumed record, 409 for a conflict, 413 for file size, 415 for media format, 429 for proxy rate limits, 502 for invalid model output and 503 for an unavailable service. Database date strings without an offset represent UTC unless a field is explicitly described as local time.

## Internal HTTP calls

Only the backend contacts Python using X-AI-Key on the private network. Vision serves GET /health, POST /regions and multipart POST /detect. Demand serves GET /metrics and POST /predict. No Python service receives database credentials. The user interface sends only a stored run ID when it asks to change occupancy.
