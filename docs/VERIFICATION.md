# Verification record

## Executed on the development host

- Java 21, Maven 3.9.11, Spring Boot 3.5.16 and MySQL 8.4.13. Flyway created the schema and seeded facilities. The Maven package build passed six tests with the MySQL test enabled. They cover registration normalization, compatibility, hourly boundaries, ownership, model response checks, rollback, concurrent allocation, duplicate requests and payment retries.
- The concurrency test sent two requests for a single compact space. One succeeded and the other returned a conflict. A failed payment left the space occupied. A repeated successful payment left just one successful record.
- Python 3.12 ran two tests per service. The four tests passed. Inputs include ambiguous polygons, low confidence, invalid media, invalid training time steps, wrong service keys and impossible occupancy counts.
- The React production build passed. A Chromium walkthrough exercised admin login, charts, vehicle registration, entry and successful exit, plus a 390-pixel mobile layout check. A separate API smoke run checked that a driver received 403 for the admin dashboard, plus a declined payment and an idempotent retry.
- The integrated services processed the Ultralytics example bus photograph with YOLO11n. A duplicate upload and an attempt to update occupancy from a still were rejected. A test MP4 made by repeating the photo exercised decoding, inference, a calibrated region, an applied event and a manual reset. This checks software integration only. It cannot establish field accuracy, motion tracking or resistance to occlusions.
- Four estimators were compared on 2,880 synthetic hourly observations. The selected random forest had MAE 4.34 and RMSE 5.49 vehicles on 432 held-out synthetic hours at a capacity of 100. See synthetic-evaluation.json for the unrounded results.
- Docker Compose parsed the standard AI profile and trained-model overlay successfully. The shell setup was run twice to check that it preserved generated credentials.

## Remaining verification

The host did not provide a Docker engine. Tests ran the processes directly. The complete container builds, container-to-container networking, Nginx rate limiting and Windows PowerShell setup still need a local run. No deployment, live camera validation, production security audit, external payment integration or load-test result is claimed. The demo recording uses local test accounts and simulated transactions.
