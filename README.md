# SmartPark

SmartPark is a local portfolio project for managing parking at multiple locations. The working application includes driver accounts, an admin console, a slot map, entry and exit tickets, simulated payments, camera analysis and a one-hour occupancy forecast.

**Start with the manual visit below.** Both Python services are optional. Keep this demonstration on your own machine. Use fictitious registration numbers and media that you have permission to process.

## Run on Windows

Install Docker Desktop with Linux containers and Docker Compose v2 or later. Start Docker Desktop. Extract the ZIP, open PowerShell inside the SmartPark folder containing compose.yaml and run the following commands.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\setup.ps1
docker compose up --build -d
docker compose ps
```

The execution policy option applies to this PowerShell process. You can also create .env manually from .env.example using independent long random secrets. Choose a 12–72 byte admin password. Do not commit .env. On macOS or Linux, replace the first line with `sh setup.sh`.

When the web service is running, open [SmartPark on localhost](http://localhost:3000). Choose **Create account** to register a driver. For administration, read ADMIN_EMAIL and ADMIN_PASSWORD from the generated .env file. These details create the admin only on first startup. Changing the password in .env does not reset an existing database account.

### Turn on both AI services

```powershell
docker compose --profile ai up --build -d
docker compose --profile ai ps
```

You can also start the whole stack with the second set of commands directly after setup. To build a single assistant service, substitute the profile `vision` or `demand` for `ai`. Initial builds need internet access for packages and the verified YOLO11n checkpoint. Allow extra time and disk space for PyTorch. A GPU is optional. The image targets x86-64 Linux.

To stop all services while preserving MySQL data, run `docker compose --profile ai down`. Keep .env and the named parking_data volume together. Avoid removing the volume unless you intend to delete the database.

## First five minutes

1. Choose Campus Garage. A clean database has 32 spaces across two floors here, plus 16 at City Centre. The overview refreshes every 30 seconds and has a manual refresh button.
2. Open **Vehicle entry**. Register a fictional car such as UK07AB1234. Select **Park vehicle**. On a fresh database, the first space is Ground C01. A ticket contains the slot, plate, rate, server time and unique identifier.
3. Try another entry for the same car. It should fail. Open **Exit & payment**, tick the declined payment option and press **Pay & exit**. The ticket stays active.
4. Untick the option and pay again. A visit up to one hour costs ₹30 for a car. The slot becomes available. **History** keeps the visit. Search by plate, space code or ticket identifier.
5. Sign out. Use the admin account to add floors, reserve a space, view analytics and try the AI tools. Admins can manage all tickets. Drivers see only their own vehicles and visits.

## Camera walkthrough

1. Start the vision service. In **Camera monitor**, select Campus gate or add a camera for an existing floor.
2. Upload a JPEG or PNG of the parking area. The app initially uses the file modification time. Correct it to the actual local capture time. Run detection. The last frame shows amber boxes, detected types and confidence scores. A supported vehicle category can prefill the registration form. Enter and verify the plate yourself.
3. Select a slot, click its polygon corners in order and choose **Set polygon**. Repeat for other visible slots. Green outlines must not overlap. Save the layout. A moved or zoomed camera requires new calibration.
4. Upload a different, freshly captured MP4 from the same view. Use a clip no longer than 30 seconds, up to 15 MB and 4K. Enable the automatic update checkbox or review the results and choose **Validate & apply video** within two minutes of capture.
5. Inspect each decision. A single photo cannot update occupancy. Duplicate bytes for a camera, stale captures, changed layouts, active tickets, reservations and manual holds are protected. An uncertain match goes to review. The map may show a physically occupied bay without a ticket. Only the ticket flow can charge a driver.

This is upload-based monitoring. Continuous live camera streaming and automatic plate OCR are outside this implementation. The operator supplies the capture time. This does not prove camera identity or guarantee that the view is unobstructed. Evaluate detection on labelled footage from the actual site before operational use.

## Demand walkthrough

The demand container trains on 120 days of synthetic hourly data during its build. **Demand forecast** compares model errors, generates a next-hour estimate and shows actual occupancy after a target time passes. The model estimates vehicles parked at that instant, rather than total arrivals during the hour. The dashboard labels the training source.

To try real history, export hourly occupancy for one location in **Demand forecast**. A new installation has no completed hourly snapshots yet. Collect at least 240 consecutive hourly points. See [Training and data](docs/ENGINEERING.md) for retraining. Never claim the synthetic evaluation as real parking accuracy.

## Development and tests

For a non-container setup, use Java 21, Maven 3.9.x, MySQL 8.4, Node.js 24, npm and Python 3.12. Create an empty smartpark database and a dedicated user with schema migration rights on this database. Supply DB_USER, DB_PASSWORD, ADMIN_EMAIL, ADMIN_PASSWORD and AI_KEY in your process environment. DB_URL defaults to a local MySQL server on port 3306. Spring Boot does not load the root .env automatically outside Compose.

In PowerShell at the repository root, after generating .env, load its generated single-line values with this command in each server terminal. For an existing MySQL server, set DB_USER and DB_PASSWORD to match its dedicated user.

```powershell
Get-Content .env | Where-Object { $_ -match '^[A-Z_]+=' } | ForEach-Object {
  $name, $value = $_ -split '=', 2
  [Environment]::SetEnvironmentVariable($name, $value, 'Process')
}
```

| Working directory | Command | Result |
| --- | --- | --- |
| backend | `mvn test` | Domain, permission and AI response checks. MySQL test is opt-in. |
| backend | `mvn spring-boot:run` | Backend and Flyway migrations on port 8080 |
| frontend | `npm ci` then `npm run dev` | Open http://localhost:5173. Vite proxies /api to Java. |
| frontend | `npm run build` | Production assets under dist |
| services/demand | `python train.py` then `python -m uvicorn app:app --port 8002` | Train the demo model and serve forecasts |
| services/vision | `python -m uvicorn app:app --port 8001` | Vision API. Place the trusted yolo11n.pt file in this directory first. |

Before running each Python service, create a separate virtual environment from its own directory using `py -3.12 -m venv .venv` and activate it with `.\.venv\Scripts\Activate.ps1`. On Linux use `python3.12 -m venv .venv` and `. .venv/bin/activate`. For vision, first install the CPU wheels using `python -m pip install torch==2.8.0 torchvision==0.23.0 --index-url https://download.pytorch.org/whl/cpu`. The vision Dockerfile gives the official weights URL and SHA-256. For either service run `python -m pip install -r requirements.txt -r ../../tests/requirements.txt` followed by `python -m pytest -q` from the service directory.

For a repeatable MySQL test, point DB_URL at a **disposable test database**, set all backend environment variables, then run `$env:RUN_MYSQL_TESTS='true'` and `mvn test` from backend. This test inserts a facility, cars and tickets. Do not run it against a live system.

For an API check against a fresh local Compose demo, install `python -m pip install -r tests/requirements.txt` and run `python tests/api_smoke.py` at the root. It creates a driver and a paid test ticket. Set SMARTPARK_URL to http://127.0.0.1:8080 for direct Java testing. The included [Postman collection](docs/SmartPark.postman_collection.json) offers the same flow. Set a private collection password and use a fresh email and plate on each run.

## If something goes wrong

| Symptom | What to check |
| --- | --- |
| Port 3000 in use | Set WEB_PORT in .env to an unused local port and recreate web. |
| Backend unhealthy | Check `docker compose logs --tail=100 mysql backend`. Confirm the original database credentials. |
| 401 or 403 | Sign in again. Admin routes require ADMIN. Keep the session cookie and request a new CSRF token after logout. |
| 409 | Check duplicate plate, active ticket, full facility, reused media or stale camera results. |
| 413 or 415 | Reduce the file size and check the real media format. Renaming the extension is insufficient. |
| AI offline | Check `docker compose --profile ai logs --tail=100 vision demand`. Manual parking works when these services are absent. |
| Charts are empty | Complete a ticket, collect hourly snapshots or wait for a forecast target to pass. |

## More details

- [Engineering guide and diagrams](docs/ENGINEERING.md)
- [REST examples](docs/API.md)
- [Verification notes](docs/VERIFICATION.md)
- [Synthetic model report](docs/synthetic-evaluation.json)

Payments are simulated. No card details are requested. The local stack uses HTTP on the loopback interface. Before any real deployment, configure HTTPS, secure session cookies, an appropriate secret store, backups, retention and privacy controls, trusted camera authentication and operational monitoring. Check dependency and model licences, including Ultralytics licensing, before distributing a product.
