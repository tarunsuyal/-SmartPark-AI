import React, { useEffect, useState } from "react";
import {
  BarChart,
  Bar,
  LineChart,
  Line,
  XAxis,
  YAxis,
  Tooltip,
  ResponsiveContainer,
  CartesianGrid,
} from "recharts";
import { Link } from "react-router-dom";
import { api, useGet, date, fields, title, money } from "./api";

function Chart({ name, data, x, y, second, line = false }) {
  const Graph = line ? LineChart : BarChart,
    Series = line ? Line : Bar;
  return (
    <div className="panel">
      <h2>{name}</h2>
      {!data?.length ? (
        <p>Waiting for recorded activity.</p>
      ) : (
        <ResponsiveContainer width="100%" height={220}>
          <Graph data={data} margin={{ top: 20, right: 14, left: -18 }}>
            <CartesianGrid stroke="#e2e9eb" vertical={false} />
            <XAxis dataKey={x} fontSize={11} minTickGap={24} />
            <YAxis fontSize={11} />
            <Tooltip />
            <Series
              dataKey={y}
              stroke="#08765b"
              fill="#0f956f"
              strokeWidth={2}
              maxBarSize={34}
            />
            {second && (
              <Series
                dataKey={second}
                fill="#7362c8"
                stroke="#7362c8"
                strokeWidth={2}
                maxBarSize={34}
              />
            )}
          </Graph>
        </ResponsiveContainer>
      )}
    </div>
  );
}
function PickFloor({ floors }) {
  return (
    <select aria-label="Floor" name="floorId" required>
      <option value="">Choose floor</option>
      {floors.map((f) => (
        <option value={f.id} key={f.id}>
          {f.label}
        </option>
      ))}
    </select>
  );
}
function useFacility(loc, tick) {
  const { data: floors = [], error } = useGet(
    "/parking/floors?locationId=" + loc,
    tick,
  );
  const { data: slots = [], error: err } = useGet(
    "/parking/slots?locationId=" + loc,
    tick,
  );
  return { floors, slots, error: error || err };
}
export function Admin({ loc, tick, busy, perform }) {
  const { floors, slots, error } = useFacility(loc, tick);
  const { data: d, error: issue } = useGet(
    "/admin/dashboard?locationId=" + loc,
    tick,
  );
  function add(path) {
    return (e) => {
      e.preventDefault();
      const form = e.currentTarget,
        body = fields(e);
      if (path === "floors") body.locationId = loc;
      perform(async () => {
        await api("/admin/" + path, "post", body);
        form.reset();
      }, "Facility updated");
    };
  }
  const daily = d?.daily.slice().reverse();
  return (
    <div className="stack">
      {(issue || error) && <p className="error">{issue || error}</p>}
      {d && (
        <>
          <div className="stats">
            {[
              ["Active tickets", d.active],
              ["Paid revenue", money(d.revenue)],
              ["Avg. stay", d.minutes + " min"],
              ["Peak hour", d.hours.length ? d.hours[0].hr + ":00" : "—"],
            ].map(([k, v]) => (
              <article key={k}>
                <small>{k}</small>
                <strong>{v}</strong>
              </article>
            ))}
          </div>
          <div className="split">
            <Chart name="Daily entries" data={daily} x="day" y="entries" />
            <Chart
              name="Revenue by entry date (₹)"
              data={daily}
              x="day"
              y="revenue"
            />
          </div>
          <p>
            {d.vision.runs} detection runs · {d.vision.processed} processed ·
            Last processed capture received {date(d.vision.last_update)}
          </p>
        </>
      )}
      <section className="panel stack">
        <h2>Configure parking</h2>
        <form className="rowform" onSubmit={add("locations")}>
          <input name="name" placeholder="New location" required />
          <input name="address" placeholder="Address" required />
          <button disabled={busy}>Add location</button>
        </form>
        <form className="rowform" onSubmit={add("floors")}>
          <input name="label" placeholder="Floor label" required />
          <input
            type="number"
            name="level"
            placeholder="Level number"
            required
          />
          <button disabled={busy}>Add floor</button>
        </form>
        <form className="rowform" onSubmit={add("slots")}>
          <PickFloor floors={floors} />
          <input name="code" placeholder="Space code" required />
          <select name="category">
            <option>COMPACT</option>
            <option>LARGE</option>
            <option>MOTORCYCLE</option>
          </select>
          <button disabled={busy}>Add space</button>
        </form>
      </section>
      <form
        className="panel stack"
        onSubmit={(e) => {
          e.preventDefault();
          const f = fields(e);
          perform(
            () => api("/admin/slots/" + f.id, "patch", { status: f.status }),
            "Space updated",
          );
        }}
      >
        <h2>Manual override</h2>
        <p>
          Occupied, reserved and closed spaces stay protected until you release
          them. An active ticket must be paid first.
        </p>
        <div className="rowform">
          <select name="id" aria-label="Space" required>
            <option value="">Select space</option>
            {slots.map((s) => (
              <option key={s.id} value={s.id}>
                {s.label} · {s.code} · {title(s.status)}
              </option>
            ))}
          </select>
          <select name="status" aria-label="New state">
            {["AVAILABLE", "RESERVED", "OUT_OF_SERVICE", "OCCUPIED"].map(
              (t) => (
                <option key={t} value={t}>
                  {title(t)}
                </option>
              ),
            )}
          </select>
          <button disabled={busy}>Update status</button>
        </div>
      </form>
    </div>
  );
}

export function Vision({ loc, tick, busy, perform }) {
  const { data: cameras = [], error } = useGet(
    "/ai/cameras?locationId=" + loc,
    tick,
  );
  const { data: health, error: offline } = useGet("/ai/health", tick);
  const { floors, slots } = useFacility(loc, tick);
  const [choice, pick] = useState(0);
  const camera = cameras.find((c) => c.id === choice) || cameras[0];
  return (
    <div className="stack">
      <div className="panel stack">
        <div className="bar">
          <h2>Camera source</h2>
          <small>
            {offline
              ? "Offline · manual mode"
              : health?.status || "Checking service…"}
          </small>
        </div>
        {error && <p className="error">{error}</p>}
        <div className="rowform">
          <select
            aria-label="Camera"
            value={camera?.id || ""}
            onChange={(e) => pick(Number(e.target.value))}
          >
            {cameras.map((c) => (
              <option key={c.id} value={c.id}>
                {c.code}
              </option>
            ))}
          </select>
          <form
            className="rowform"
            onSubmit={(e) => {
              e.preventDefault();
              const f = fields(e);
              perform(
                async () => pick((await api("/ai/cameras", "post", f)).id),
                "Camera added",
              );
            }}
          >
            <PickFloor floors={floors} />
            <input name="code" placeholder="New camera name" required />
            <button className="secondary" disabled={busy}>
              Add camera
            </button>
          </form>
        </div>
      </div>
      {camera ? (
        <Monitor
          key={camera.id}
          camera={camera}
          slots={slots.filter((b) => b.floor_id === camera.floor_id)}
          {...{ tick, busy, perform }}
        />
      ) : (
        <p>Add a camera on a configured floor.</p>
      )}
    </div>
  );
}
function Monitor({ camera, slots, tick, busy, perform }) {
  const path = "/ai/cameras/" + camera.id + "/regions";
  const saved = useGet(path, tick),
    history = useGet("/ai/detection-history?cameraId=" + camera.id, tick);
  const [layout, edit] = useState(null),
    [points, draw] = useState([]),
    [slot, select] = useState(""),
    [run, set] = useState(),
    [events, show] = useState([]);
  const shapes = layout ?? saved.data ?? [];
  const code = (id) => slots.find((b) => b.id === Number(id))?.code || id;
  function detect(e) {
    e.preventDefault();
    const data = new FormData(e.currentTarget);
    data.set("cameraId", camera.id);
    data.set("capturedAt", new Date(data.get("capturedAt")).toISOString());
    perform(async () => {
      show([]);
      set(null);
      draw([]);
      const result = await api("/ai/vehicle-detection", "post", data);
      set(result);
      if (data.has("apply") && result.samples.length >= 3 && shapes.length)
        show(
          await api("/ai/occupancy-update", "post", { runId: result.runId }),
        );
    }, "Analysis finished");
  }
  function click(e) {
    if (!slot || points.length >= 16) return;
    const r = e.currentTarget.getBoundingClientRect();
    draw([
      ...points,
      [(e.clientX - r.left) / r.width, (e.clientY - r.top) / r.height],
    ]);
  }
  const coords = (points) =>
    points.map(([x, y]) => [1000 * x, 1000 * y].join(",")).join(" ");
  return (
    <>
      <form className="panel stack" onSubmit={detect}>
        <h2>Analyse media</h2>
        <p>
          Upload a JPEG, PNG or MP4 up to 15 MB and 30 seconds. A still image is
          for preview and calibration. Use fresh footage from the same fixed
          camera for updates.
        </p>
        <div className="rowform">
          <input
            type="file"
            name="file"
            required
            accept="image/jpeg,image/png,video/mp4"
            onChange={(e) => {
              const f = e.target.files[0];
              if (f) {
                const d = new Date(f.lastModified);
                e.target.form.elements.capturedAt.value = new Date(
                  +d - d.getTimezoneOffset() * 60000,
                )
                  .toISOString()
                  .slice(0, 19);
              }
            }}
          />
          <label>
            Capture time (local)
            <input type="datetime-local" name="capturedAt" step="1" required />
          </label>
        </div>
        <label className="check">
          <input
            type="checkbox"
            name="apply"
            disabled={!shapes.length || layout !== null}
          />{" "}
          Apply consistent video observations automatically (within 2 minutes)
        </label>
        <button disabled={busy}>{busy ? "Working…" : "Run detection"}</button>
      </form>
      {run && (
        <section className="panel stack">
          <h2>
            {run.totalVehicles} vehicles in final frame · {run.samples.length}{" "}
            frames sampled
          </h2>
          <div className="preview" onClick={click}>
            <img
              alt="Last sampled frame"
              src={"data:image/jpeg;base64," + run.preview}
            />
            <svg viewBox="0 0 1000 1000" preserveAspectRatio="none">
              {shapes.map((r) => (
                <polygon
                  key={r.slotId}
                  points={coords(r.polygon)}
                  stroke="#82ffcf"
                  strokeWidth="4"
                  fill="#48fdae35"
                />
              ))}
              {run.detectedVehicles.map(({ box: [x, y, r, b] }, i) => (
                <rect
                  key={i}
                  x={x * 1000}
                  y={y * 1000}
                  width={(r - x) * 1000}
                  height={(b - y) * 1000}
                  stroke="#ffbd44"
                  strokeWidth="5"
                  fill="none"
                />
              ))}
              <polyline
                points={coords(points)}
                stroke="white"
                strokeWidth="4"
                fill="none"
              />
              {points.map(([x, y], i) => (
                <circle
                  key={i}
                  cx={1000 * x}
                  cy={1000 * y}
                  r="7"
                  fill="white"
                />
              ))}
            </svg>
          </div>
          <p>
            {run.detectedVehicles
              .map(
                (v) =>
                  v.vehicleType + " " + Math.round(100 * v.confidence) + "%",
              )
              .join(" · ") || "No vehicle boxes detected."}
          </p>
          <div className="inline">
            {[
              ...new Set(
                run.detectedVehicles
                  .filter((d) => d.vehicleType !== "BUS")
                  .map((d) => d.vehicleType),
              ),
            ].map((category) => (
              <Link
                key={category}
                to="/entry"
                state={{ category }}
                className="button secondary"
              >
                Register {title(category).toLowerCase()}
              </Link>
            ))}
          </div>
          <p>
            {Object.entries(run.samples.at(-1).states)
              .map(([id, s]) => code(id) + " " + title(s))
              .join(" · ") || "No configured regions for this run."}
          </p>
          {events.map((a) => (
            <div key={a.slot_id}>
              {code(a.slot_id)} · {a.decision} · {a.reason}
            </div>
          ))}
          {run.samples.length >= 3 && !events.length && shapes.length > 0 && (
            <button
              disabled={busy || layout !== null}
              onClick={() =>
                perform(
                  async () =>
                    show(
                      await api("/ai/occupancy-update", "post", {
                        runId: run.runId,
                      }),
                    ),
                  "Update processed",
                )
              }
            >
              Validate & apply video
            </button>
          )}
          <h2>Calibrate parking spaces</h2>
          <p>
            Select a space and click its corners in order on the image. Use 3–16
            points. Save the layout before uploading a new clip.
          </p>
          <div className="rowform">
            <select
              aria-label="Space to draw"
              value={slot}
              onChange={(e) => {
                select(e.target.value);
                draw([]);
              }}
            >
              <option value="">Select space</option>
              {slots.map((b) => (
                <option key={b.id} value={b.id}>
                  {b.code}
                </option>
              ))}
            </select>
            <button
              className="secondary"
              onClick={() => draw(points.slice(0, -1))}
            >
              Undo point
            </button>
            <button
              disabled={points.length < 3}
              onClick={() => {
                edit([
                  ...shapes.filter((r) => r.slotId !== Number(slot)),
                  { slotId: Number(slot), polygon: points },
                ]);
                draw([]);
              }}
            >
              Set polygon
            </button>
          </div>
          <div className="inline">
            {shapes.map((r) => (
              <button
                className="secondary"
                key={r.slotId}
                onClick={() => edit(shapes.filter((a) => a !== r))}
              >
                {code(r.slotId)} ×
              </button>
            ))}
          </div>
          <button
            disabled={busy || !layout?.length || !saved.data}
            onClick={() =>
              perform(async () => {
                await api(path, "put", layout);
                edit(null);
                set(null);
              }, "Calibration saved. Use a new video.")
            }
          >
            Save layout
          </button>
        </section>
      )}
      <section className="panel stack">
        <h2>Detection history</h2>
        {saved.error && <p className="error">{saved.error}</p>}
        <p>
          {shapes.length} calibrated spaces · {camera.code}
        </p>
        {!history.data?.length && <p>{history.error || "No runs yet."}</p>}
        {history.data?.map((row) => (
          <div className="bar" key={row.id}>
            <span>{date(row.captured_at)}</span>
            <span>{row.vehicles} vehicles</span>
            <small>{row.applied ? "Processed" : "Preview"}</small>
          </div>
        ))}
      </section>
    </>
  );
}

export function Demand({ loc, tick, busy, perform }) {
  const metrics = useGet("/ai/model-performance", tick);
  const history = useGet("/ai/predictions?locationId=" + loc, tick);
  const snapshots = useGet("/ai/snapshots?days=90&locationId=" + loc, tick);
  const [forecast, set] = useState();
  const d = metrics.data;
  const series = history.data
    ?.slice()
    .reverse()
    .map((r) => ({
      time: date(r.target_at),
      forecast: r.predicted_count,
      actual: r.actual,
    }));
  const weekly = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"].map(
    (day, n) => {
      const rows =
        snapshots.data?.filter((r) => new Date(r.timestamp).getDay() === n) ||
        [];
      return {
        day,
        occupancy: rows.length
          ? Math.round(
              (100 *
                rows.reduce((sum, r) => sum + r.occupied / r.capacity, 0)) /
                rows.length,
            )
          : null,
      };
    },
  );
  function download() {
    const csv = [
      "timestamp,occupied,capacity",
      ...snapshots.data.map((r) =>
        [r.timestamp, r.occupied, r.capacity].join(","),
      ),
    ].join("\n");
    const url = URL.createObjectURL(new Blob([csv], { type: "text/csv" }));
    const a = document.createElement("a");
    a.href = url;
    a.download = "location-" + loc + ".csv";
    a.click();
    setTimeout(() => URL.revokeObjectURL(url), 2000);
  }
  return (
    <div className="stack">
      <section className="panel stack">
        <div className="bar">
          <h2>Next hour</h2>
          <button
            disabled={busy || !d}
            onClick={() =>
              perform(async () =>
                set(await api("/ai/predictions?locationId=" + loc, "post")),
              )
            }
          >
            Generate forecast
          </button>
        </div>
        {metrics.error ? (
          <p className="error">{metrics.error}</p>
        ) : d ? (
          <p>
            Training data · <b>{d.source}</b> · {d.observations} hourly
            observations · Selected model · {d.model}
          </p>
        ) : (
          <p>Checking prediction service…</p>
        )}
        {forecast && (
          <aside className="ticket">
            <h2>
              {forecast.predictedVehicles} vehicles ·{" "}
              {forecast.predictedOccupancy}% occupied
            </h2>
            <p>
              {forecast.demandLevel} demand at {date(forecast.target)} ·{" "}
              {forecast.source}
            </p>
          </aside>
        )}
        {d && (
          <>
            <p>
              Held-out test · MAE {d.test.mae.toFixed(2)} vehicles · RMSE{" "}
              {d.test.rmse.toFixed(2)} vehicles · {d.testHours} hours
            </p>
            <details>
              <summary>Compare validation scores</summary>
              {Object.entries(d.validation).map(([m, v]) => (
                <p key={m}>
                  {m} · MAE {v.mae.toFixed(2)} · RMSE {v.rmse.toFixed(2)}
                </p>
              ))}
            </details>
          </>
        )}
      </section>
      {(history.error || snapshots.error) && (
        <p className="error">{history.error || snapshots.error}</p>
      )}
      <Chart
        name="Forecast (green) and actual (purple) · vehicles"
        data={series}
        x="time"
        y="forecast"
        second="actual"
        line
      />
      <p>Actual counts appear once the predicted hour has passed.</p>
      <Chart
        name="Average occupancy by weekday (%)"
        data={snapshots.data?.length ? weekly : []}
        x="day"
        y="occupancy"
      />
      <button
        disabled={!snapshots.data?.length}
        className="secondary"
        onClick={download}
      >
        Export hourly occupancy · last 90 days
      </button>
    </div>
  );
}
