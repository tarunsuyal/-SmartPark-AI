# A guided tour of the implementation

## Where to start

Read the files in this order. Java paths in the table are relative to backend/src/main/java/in/smartpark/.

| File | What to look for |
| --- | --- |
| Rules.java | Vehicle and slot enums, supported Indian plate patterns and fee rounding |
| SmartPark.java | Application entry point and injectable UTC clock |
| Accounts.java | Account entity, JPA email lookup and public profile projection |
| Security.java | Access rules, CSRF, session sign-in, BCrypt, account bootstrap and exception responses |
| Store.java | Parameterized JDBC, generated keys and occupancy audit rows |
| ParkingApi.java | Input records, Bean Validation, history, dashboards and facility commands |
| ParkingService.java | Transaction boundaries, ownership checks, allocation and payment changes |
| AiClient.java | Authenticated private HTTP calls and timeouts |
| VisionApi.java | Calibration, upload limits, inference checks and camera update rules |
| DemandApi.java | Prediction validation, historical reconstruction and export |
| backend/src/main/resources/db/migration/ | Flyway executes the schema, seed and historical indexes in version order |
| frontend/src/main.jsx | Login, navigation, slot map, profile, entry, exit and visit history |
| frontend/src/api.js | Axios, session expiry, CSRF requests, query state and display helpers |
| frontend/src/reports.jsx | Lazily loaded admin controls, charts, camera polygon editor and forecasts |
| frontend/src/style.css | Responsive layout, parking map, status colours and authentication illustration |
| services/vision/app.py | OpenCV decoding, YOLO inference, polygon validation and matching |
| services/demand/train.py and app.py | Hourly dataset, chronological evaluation, saved model and prediction HTTP API |

## Services and trust boundaries

```mermaid
flowchart TD
  Browser["React browser"] --> Web["Nginx or Vite"]
  Web --> API["Spring Boot"]
  API --> Account["JPA account repository"]
  API --> Parking["JDBC transactions"]
  Account --> MySQL[("MySQL 8.4")]
  Parking --> MySQL
  API --> Vision["FastAPI vision"]
  API --> Demand["FastAPI demand"]
  Vision --> YOLO["OpenCV and YOLO11n"]
  Demand --> Model["Saved scikit-learn model"]
```

Only Java has the application database password. JPA is a convenient fit for account lookups. Parameterized SQL makes the locking reads, generated keys and aggregates explicit. Both participate in Spring transactions. Request records limit the fields accepted from the client. The account view excludes the password hash.

## Database relationships

```mermaid
erDiagram
  USERS ||--o{ VEHICLES : owns
  VEHICLES ||--o{ PARKING_TICKETS : visits
  PARKING_LOCATIONS ||--o{ PARKING_FLOORS : contains
  PARKING_FLOORS ||--o{ PARKING_SLOTS : contains
  PARKING_SLOTS ||--o{ PARKING_TICKETS : assigned
  PARKING_TICKETS ||--o{ PAYMENTS : attempts
  PARKING_FLOORS ||--o{ CAMERA_SOURCES : monitors
  CAMERA_SOURCES ||--o{ CAMERA_REGIONS : calibrates
  PARKING_SLOTS ||--o{ CAMERA_REGIONS : maps
  CAMERA_SOURCES ||--o{ DETECTION_RUNS : analyses
  PARKING_SLOTS ||--o{ OCCUPANCY_EVENTS : changes
  DETECTION_RUNS o|--o{ OCCUPANCY_EVENTS : evidence
  USERS o|--o{ OCCUPANCY_EVENTS : acts
  PARKING_TICKETS o|--o{ OCCUPANCY_EVENTS : triggers
  PARKING_LOCATIONS ||--o{ PARKING_DEMAND_PREDICTIONS : forecasts
```

A slot stores the latest state. The ticket preserves a visit. The payment table records both declined and successful attempts. An occupancy event records what changed, who or what requested it, and the decision. Slot counts and percentages are derived from the current rows.

## Trace one transaction

```mermaid
sequenceDiagram
  participant UI as React
  participant API as Spring Boot
  participant DB as MySQL
  UI->>API: Vehicle, location and request UUID
  API->>DB: Lock vehicle and check previous requests
  API->>DB: Lock first available compatible slot
  alt Space found
    API->>DB: Insert ticket, change slot and append event
    DB-->>API: Commit
    API-->>UI: Ticket and rate
  else No compatible slot
    API->>DB: Roll back
    API-->>UI: 409 Conflict
  end
```

Cars try COMPACT before LARGE. Trucks require LARGE and motorcycles require MOTORCYCLE. Within each size the database orders by floor number and then code. Codes sort lexicographically, so use C01, C02 and C10. Locking and unique generated columns enforce one active ticket per slot and vehicle. When a ticket closes its generated keys become NULL. Previous visits remain available. A retry reuses a request UUID. A different payment attempt needs a new UUID.

A car parked from 10:10 to 11:25 costs two started hours × ₹30 = ₹60. An exact 60-minute stay costs ₹30. Motorcycles cost ₹10 per started hour and trucks ₹50. Successful exits update payment, ticket, slot and event together. A decline commits only the failed attempt. Rates are copied to the ticket at entry so later policy changes cannot change an open visit.

**Complexity.** At most two size queries are needed. A matching index narrows the search. A joined ordered query can still sort n candidates in O(n log n) and wait for locks. Check EXPLAIN before claiming constant time. An in-memory priority queue would need coordination across servers. A database constraint enforces the invariant even with multiple processes. History pages use a stable timestamp and ID order. Leading wildcard searches can scan many rows. Historical replay uses a HashMap for the current state of each slot and an ArrayList for hourly results. For e ordered events, h hours and s slots, replay takes O(e + hs) after retrieval and uses O(e + s + h) memory. For large sites use incremental hourly snapshots.

## Vision reasoning

1. An admin supplies a camera, capture time and media. Java checks bytes and bounds, deduplicates by camera and SHA-256, then retrieves the current polygon version.
2. OpenCV samples up to six video frames. Ultralytics prepares model input and returns boxes in original-frame coordinates. The service converts them to fractions between zero and one. Each box is [left, top, right, bottom]. Confidence describes the class detection.
3. For each vehicle and slot compute intersection area divided by union area. The first-pass thresholds are 0.25 IoU, 0.55 confidence and a 0.10 margin over a competing slot. Conflicts, weak matches and very dark or uniform frames go to review. Matching costs approximately O(frames × detections × slots) for small bounded polygons, plus sorting candidates and inference.
4. Java validates the camera, version, allowed classes, scores, coordinates, slot IDs and observation count. A minimum of three consistent samples is required. The stored run is locked before applying changes. Newer decisions, active tickets and manual protection take precedence. A failed call never changes the parking record.
5. Preview pixels are returned to the operator and removed before the run is saved. The service retains the media digest, box data, timestamps and decisions. The app does not retain raw clips. Production deployments should define retention and cleanup policies.

A missed vehicle in all frames can make a camera-only slot appear free. A camera cannot charge a user, establish plate ownership or close an active visit. False positives also remain possible. Validate the thresholds against site-specific day, night, rain and occlusion examples.

## Training and data

The model receives the target local hour, weekday, month, weekend indicator and current occupied fraction. It predicts the fraction one hour later, then scales it by usable capacity. The initial dataset simulates a 100-space site with weekday and weekend peaks plus seeded noise. The demo assumes unchanged usable capacity over the next hour. LOW is below 50%, MEDIUM below 80% and HIGH at least 80%.

Use the earliest 70% of time-ordered examples to train. Compare a last-value baseline, linear regression, tree and random forest by MAE on the next 15%. Refit the selected estimator on the first 85% and score the final 15% once. MAE measures the average absolute miss in vehicles. RMSE weights large errors more heavily. The supplied synthetic report contains the measured results. Do not infer field accuracy from these results.

For retraining, export a CSV from a single facility. Use local hourly timestamps in Asia/Kolkata, one timestamp per hour, with columns timestamp, occupied, capacity. Exported snapshots reconstruct the recorded state, which may differ from physical ground truth. Check missing intervals, closures and outages before training. The trainer rejects gaps, duplicate times, missing data, invalid counts and fewer than 240 observations.

From services/demand with its environment active run `python train.py --csv path/to/location-1.csv`. Restart the local prediction server to clear its cached model. For Compose, use the included overlay after training locally.

```sh
docker compose -f compose.yaml -f compose.trained.yaml --profile demand up -d --force-recreate demand
```

Only load artifacts generated by your own trusted training job. The deployment serves one model at a time. A site-specific model should only be interpreted for the facility it was trained on. For a multi-site rollout, map each location to its own model and compare against a local baseline.

## Interview and portfolio notes

- Implemented transactional parking entry and simulated exit payments in Spring Boot and MySQL, with a concurrency test for two drivers competing for one space.
- Integrated YOLO vehicle detection with configurable parking polygons, stale-result checks and manual overrides.
- Compared four one-hour forecasting approaches on chronological synthetic data and built a React view comparing forecasts with recorded occupancy.
