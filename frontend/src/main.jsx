import React, { useEffect, useState } from "react";
import { createRoot } from "react-dom/client";
import {
  BrowserRouter,
  NavLink,
  Routes,
  Route,
  Navigate,
  Link,
  useLocation,
} from "react-router-dom";
import {
  LayoutGrid,
  CarFront,
  ArrowRight,
  ArrowDownLeft,
  ArrowUpRight,
  History,
  LogOut,
  MapPin,
  ScanLine,
  ChartNoAxesCombined,
  Settings2,
  UserRound,
  Menu,
  X,
  RefreshCcw,
  Check,
  Clock3,
} from "lucide-react";
import "bootstrap/dist/css/bootstrap-utilities.min.css";
import "./style.css";
import { api, useGet, fields, money, title, date } from "./api";
const reportPage = (name) =>
  React.lazy(() =>
    import("./reports").then((module) => ({ default: module[name] })),
  );
const Admin = reportPage("Admin"),
  Vision = reportPage("Vision"),
  Demand = reportPage("Demand");

const pages = [
  ["/", "Overview", LayoutGrid],
  ["/entry", "Vehicle entry", ArrowDownLeft],
  ["/exit", "Exit & payment", ArrowUpRight],
  ["/history", "History", History],
  ["/profile", "My profile", UserRound],
];
const staff = [
  ["/admin", "Manage facility", Settings2],
  ["/vision", "Camera monitor", ScanLine],
  ["/demand", "Demand forecast", ChartNoAxesCombined],
];
function Logo() {
  return (
    <div className="logo">
      <b>P</b>SmartPark
    </div>
  );
}
function Login({ login }) {
  const [signup, set] = useState(false),
    [error, err] = useState(""),
    [busy, wait] = useState(false);
  async function submit(e) {
    e.preventDefault();
    const data = fields(e);
    wait(true);
    err("");
    try {
      if (signup) await api("/auth/register", "post", data);
      login(
        await api("/auth/login", "post", {
          email: data.email,
          password: data.password,
        }),
      );
    } catch (e) {
      err(e.message);
    } finally {
      wait(false);
    }
  }
  return (
    <main className="auth">
      <div className="poster">
        <Logo />
        <div className="pitch">
          <small>SMART PARKING MANAGEMENT</small>
          <h1>
            Find a space.
            <br />
            Get moving.
          </h1>
          <p>
            Check availability, park your vehicle and manage every visit in one
            place.
          </p>
        </div>
        <div className="art" aria-hidden="true">
          {Array.from({ length: 16 }, (_, i) => (
            <div key={i} className={i === 10 ? "target" : ""}>
              {[0, 2, 3, 5, 6, 9, 12, 14, 15].includes(i) ? (
                <span className={"car c" + i} />
              ) : i === 10 ? (
                "P"
              ) : (
                "0" + ((i % 8) + 1)
              )}
            </div>
          ))}
          <i>→ &nbsp; &nbsp; → &nbsp; &nbsp; → &nbsp; &nbsp; → </i>
        </div>
      </div>
      <section>
        <form onSubmit={submit} className="stack">
          <Logo />
          <h1>{signup ? "Create account" : "Welcome back"}</h1>
          <p>
            {signup
              ? "Register as a driver to start parking."
              : "Sign in to your SmartPark account."}
          </p>
          {signup && (
            <label>
              Full name
              <input name="name" autoComplete="name" maxLength="100" required />
            </label>
          )}
          <label>
            Email address
            <input
              name="email"
              type="email"
              autoComplete="email"
              placeholder="you@example.com"
              required
            />
          </label>
          <label>
            Password
            <input
              name="password"
              type="password"
              autoComplete={signup ? "new-password" : "current-password"}
              minLength={8}
              maxLength={72}
              placeholder="At least 8 characters"
              required
            />
          </label>
          {error && (
            <p className="error" role="alert">
              {error}
            </p>
          )}
          <button disabled={busy}>
            {busy ? "Please wait…" : signup ? "Create account" : "Sign in"}{" "}
            <ArrowRight />
          </button>
          <p>
            {signup ? "Already registered?" : "New to SmartPark?"}{" "}
            <button
              className="text"
              type="button"
              onClick={() => {
                set(!signup);
                err("");
              }}
            >
              {signup ? "Sign in" : "Create account"}
            </button>
          </p>
        </form>
      </section>
    </main>
  );
}
function Overview({ loc, tick }) {
  const { data: s, error } = useGet("/parking/status?locationId=" + loc, tick);
  const { data: slots, error: slotError } = useGet(
    "/parking/slots?locationId=" + loc,
    tick,
  );
  const [floor, setFloor] = useState(0),
    [type, setType] = useState("");
  const floors = [...new Map((slots || []).map((b) => [b.floor_id, b.label]))];
  const selected = floors.some(([id]) => id === floor) ? floor : floors[0]?.[0];
  if (error || slotError) return <p className="error">{error || slotError}</p>;
  if (!s || !slots) return <p>Loading parking spaces…</p>;
  return (
    <>
      <div className="stats">
        {[
          ["Available", s.available, "free"],
          ["Occupied", s.occupied, "used"],
          ["Reserved", s.reserved, "held"],
          ["Out of service", s.closed, "closed"],
        ].map(([label, n, c]) => (
          <article key={label}>
            <small>
              <i className={c} />
              {label}
            </small>
            <strong>{n}</strong>
          </article>
        ))}
      </div>
      <section className="panel">
        <div className="bar">
          <div>
            <h2>Parking map</h2>
            <p>
              {s.total} spaces across {floors.length} floors ·{" "}
              {s.occupancy == null ? "Closed" : s.occupancy + "% occupied"}
            </p>
          </div>
          <select
            aria-label="Category"
            value={type}
            onChange={(e) => setType(e.target.value)}
          >
            <option value="">All sizes</option>
            {["COMPACT", "LARGE", "MOTORCYCLE"].map((t) => (
              <option key={t} value={t}>
                {title(t)}
              </option>
            ))}
          </select>
        </div>
        <div className="tabs">
          {floors.map(([id, name]) => (
            <button
              key={id}
              className={selected === id ? "on" : ""}
              onClick={() => setFloor(id)}
            >
              {name}
            </button>
          ))}
        </div>
        {["COMPACT", "LARGE", "MOTORCYCLE"]
          .filter((cat) => !type || cat === type)
          .map((cat) => {
            const group = slots.filter(
              (b) => b.floor_id === selected && b.category === cat,
            );
            return group.length ? (
              <div className="lane" key={cat}>
                <small>
                  {title(cat)} ·{" "}
                  {group.filter((b) => b.status === "AVAILABLE").length} free
                </small>
                <div className="bays">
                  {group.map((b) => (
                    <div
                      key={b.id}
                      className={"bay " + b.status}
                      aria-label={b.code + " · " + title(b.status)}
                      title={b.code + " · " + title(b.status)}
                    >
                      <span>{b.code}</span>
                      {b.status === "OCCUPIED" ? (
                        <CarFront />
                      ) : b.status === "AVAILABLE" ? (
                        <Check />
                      ) : b.status === "RESERVED" ? (
                        <Clock3 />
                      ) : (
                        <X />
                      )}
                    </div>
                  ))}
                </div>
              </div>
            ) : null;
          })}
        {!slots.some(
          (b) => b.floor_id === selected && (!type || b.category === type),
        ) && <p>No matching spaces on this floor.</p>}
      </section>
    </>
  );
}
function Entry({ loc, tick, perform, busy }) {
  const suggested = useLocation().state?.category;
  const { data: vehicles = [], error } = useGet("/vehicles", tick);
  const [vehicle, choose] = useState(""),
    [ticket, set] = useState(null);
  const [key, newKey] = useState(() => crypto.randomUUID());
  function register(e) {
    e.preventDefault();
    const data = fields(e),
      form = e.currentTarget;
    perform(async () => {
      const r = await api("/vehicles", "post", data);
      choose(String(r.id));
      form.reset();
      set(null);
    }, "Vehicle registered");
  }
  function enter(e) {
    e.preventDefault();
    perform(async () => {
      set(
        await api("/parking/entry", "post", {
          locationId: loc,
          vehicleId: Number(vehicle),
          requestKey: key,
        }),
      );
      newKey(crypto.randomUUID());
    }, "Parking ticket created");
  }
  return (
    <div className="split">
      <form className="panel stack" onSubmit={enter}>
        <h2>Assign a space</h2>
        <p>We’ll select the smallest suitable space in this facility.</p>
        {error && <p className="error">{error}</p>}
        <label>
          Registered vehicle
          <select
            required
            value={vehicle}
            onChange={(e) => {
              choose(e.target.value);
              set(null);
              newKey(crypto.randomUUID());
            }}
          >
            <option value="">Select vehicle</option>
            {vehicles.map((v) => (
              <option key={v.id} value={v.id}>
                {v.plate_key} · {title(v.category)}
              </option>
            ))}
          </select>
        </label>
        <button disabled={busy || !vehicle}>
          Park vehicle <ArrowRight />
        </button>
        {ticket && (
          <aside className="ticket">
            <small>TICKET ISSUED</small>
            <h2>
              {ticket.label} · {ticket.code}
            </h2>
            <p>
              {ticket.plate_key} · {date(ticket.entered_at)} ·{" "}
              {money(ticket.hourly_rate)}/hour
            </p>
            <code>{ticket.ticket_code}</code>
          </aside>
        )}
      </form>
      <form className="panel stack" onSubmit={register}>
        <h2>Register vehicle</h2>
        {suggested && (
          <p>
            Camera suggestion · {title(suggested)}. Confirm the category and
            enter the plate manually.
          </p>
        )}
        <label>
          Registration number
          <input
            name="plate"
            required
            placeholder="UK07AB1234"
            maxLength={24}
          />
        </label>
        <label>
          Vehicle type
          <select name="category" defaultValue={suggested || "CAR"}>
            <option value="CAR">Car · ₹30/hour</option>
            <option value="MOTORCYCLE">Motorcycle · ₹10/hour</option>
            <option value="TRUCK">Truck · ₹50/hour</option>
          </select>
        </label>
        <button className="secondary" disabled={busy}>
          Add vehicle
        </button>
      </form>
    </div>
  );
}
function Visits({ exit = false, tick, perform, busy }) {
  const [q, setQ] = useState(""),
    [page, paginate] = useState(0),
    [receipt, set] = useState(null);
  const { data: rows, error } = useGet(
    "/parking/history?active=" +
      exit +
      "&page=" +
      page +
      "&search=" +
      encodeURIComponent(q),
    tick,
  );
  const [fail, simulate] = useState(false);
  const [key, renew] = useState(() => crypto.randomUUID());
  function close(row) {
    perform(
      async () => {
        set(
          await api("/parking/exit", "post", {
            requestKey: key,
            ticketCode: row.ticket_code,
            simulateFailure: fail,
          }),
        );
        renew(crypto.randomUUID());
      },
      fail
        ? "Payment declined. Ticket remains open."
        : "Payment recorded and slot released",
    );
  }
  return (
    <section className="panel stack">
      <div className="bar">
        <h2>{exit ? "Active tickets" : "All visits"}</h2>
        <input
          placeholder="Plate, ticket or space"
          aria-label="Search visits"
          value={q}
          onChange={(e) => {
            setQ(e.target.value);
            paginate(0);
          }}
        />
      </div>
      {exit && (
        <>
          <p>
            Simulated payment · Minimum one hour, rounded up per started hour.
            Final charge uses server time.
          </p>
          <label className="check">
            <input
              type="checkbox"
              checked={fail}
              onChange={(e) => simulate(e.target.checked)}
            />{" "}
            Simulate a declined payment
          </label>
        </>
      )}
      {receipt && (
        <div
          className={"ticket " + (receipt.status === "FAILED" ? "error" : "")}
        >
          <b>
            {receipt.status} · {money(receipt.amount)}
          </b>{" "}
          · {Math.ceil(receipt.duration_seconds / 60)} minutes ·{" "}
          {date(receipt.attempted_at)}
          <br />
          <code>{receipt.ticket_code}</code>
        </div>
      )}
      {error ? (
        <p className="error">{error}</p>
      ) : !rows ? (
        <p>Loading visits…</p>
      ) : rows.length === 0 ? (
        <p>No matching visits.</p>
      ) : (
        <div className="scroll">
          <table>
            <thead>
              <tr>
                {[
                  "Vehicle / ticket",
                  "Location",
                  "Entry",
                  exit ? "Rate" : "Exit",
                  exit ? "Action" : "Fee",
                ].map((v) => (
                  <th key={v}>{v}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              {rows.map((r) => (
                <tr key={r.id}>
                  <td>
                    <b>{r.plate_key}</b>
                    <details>
                      <summary>Ticket ID</summary>
                      <code>{r.ticket_code}</code>
                    </details>
                  </td>
                  <td>
                    {r.location}
                    <br />
                    {r.label} · {r.code}
                  </td>
                  <td>{date(r.entered_at)}</td>
                  <td>
                    {exit ? money(r.hourly_rate) + "/hr" : date(r.exited_at)}
                  </td>
                  <td>
                    {exit ? (
                      <button disabled={busy} onClick={() => close(r)}>
                        Pay & exit
                      </button>
                    ) : r.fee == null ? (
                      "Active"
                    ) : (
                      money(r.fee)
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <div className="bar">
        <button
          className="secondary"
          disabled={!page}
          onClick={() => paginate(page - 1)}
        >
          Previous
        </button>
        Page {page + 1}
        <button
          className="secondary"
          disabled={rows?.length !== 50}
          onClick={() => paginate(page + 1)}
        >
          Next
        </button>
      </div>
    </section>
  );
}
function App() {
  const [user, setUser] = useState(),
    [loc, select] = useState(1),
    [tick, refresh] = useState(0),
    [busy, wait] = useState(false);
  const [message, notify] = useState(null),
    [open, toggle] = useState(false);
  const where = useLocation();
  useEffect(() => {
    const expired = () => setUser(null);
    api("/profile").then(setUser).catch(expired);
    window.addEventListener("expired", expired);
    return () => window.removeEventListener("expired", expired);
  }, []);
  useEffect(() => {
    toggle(false);
    notify(null);
  }, [where.pathname, loc]);
  useEffect(() => {
    if (!user) return;
    const id = setInterval(() => refresh((v) => v + 1), 30000);
    return () => clearInterval(id);
  }, [user]);
  const { data: locations = [], error } = useGet(
    user ? "/parking/locations" : null,
    tick,
  );
  async function perform(action, msg) {
    wait(true);
    notify(null);
    try {
      await action();
      refresh((v) => v + 1);
      if (msg) notify({ text: msg });
    } catch (e) {
      notify({ error: true, text: e.message });
    } finally {
      wait(false);
    }
  }
  if (user === undefined) return <p className="p-5">Opening SmartPark…</p>;
  if (!user) return <Login login={setUser} />;
  const admin = user.role === "ADMIN";
  const props = { user, loc, tick, perform, busy };
  function links(list) {
    return list.map(([to, name, Icon]) => (
      <NavLink key={to} to={to} end>
        <Icon />
        {name}
      </NavLink>
    ));
  }
  return (
    <div className="shell">
      <nav className={open ? "show" : ""}>
        <Logo />
        <button className="mobile" onClick={() => toggle(false)}>
          <X />
          Close
        </button>
        <small>PARKING</small>
        {links(pages)}
        {admin && (
          <>
            <small>ADMINISTRATION</small>
            {links(staff)}
          </>
        )}
        <footer>
          <b>{user.name}</b>
          <p>{user.email}</p>
          <button
            onClick={() =>
              perform(async () => {
                await api("/auth/logout", "post");
                setUser(null);
              })
            }
          >
            <LogOut />
            Sign out
          </button>
        </footer>
      </nav>
      <main className="workspace">
        <header className="bar">
          <div className="inline">
            <button
              className="mobile"
              onClick={() => toggle(true)}
              aria-label="Menu"
            >
              <Menu />
            </button>
            <MapPin />
            <select
              aria-label="Parking location"
              value={loc}
              onChange={(e) => select(Number(e.target.value))}
            >
              {locations.map((l) => (
                <option value={l.id} key={l.id}>
                  {l.name}
                </option>
              ))}
            </select>
          </div>
          <button
            className="secondary"
            onClick={() => refresh(tick + 1)}
            aria-label="Refresh"
          >
            <RefreshCcw />
          </button>
        </header>
        <div className="content">
          <div className="bar heading">
            <h1>
              {[...pages, ...staff].find(([p]) => p === where.pathname)?.[1]}
            </h1>
            {where.pathname === "/" && (
              <div className="inline">
                <Link className="button secondary" to="/exit">
                  Exit vehicle
                </Link>
                <Link className="button" to="/entry">
                  Park vehicle <ArrowRight />
                </Link>
              </div>
            )}
          </div>
          {error && <p className="error">{error}</p>}
          {message && (
            <div
              role="status"
              className={"notice " + (message.error ? "error" : "")}
              onClick={() => notify(null)}
            >
              {message.text}
              <X />
            </div>
          )}
          <React.Suspense fallback={<p>Loading dashboard…</p>}>
            <Routes key={loc}>
              <Route path="/" element={<Overview {...props} />} />
              <Route path="/entry" element={<Entry {...props} />} />
              <Route
                path="/exit"
                element={<Visits key="exit" exit {...props} />}
              />
              <Route
                path="/history"
                element={<Visits key="history" {...props} />}
              />
              <Route
                path="/profile"
                element={
                  <form
                    className="panel stack"
                    onSubmit={(e) => {
                      e.preventDefault();
                      const f = fields(e);
                      perform(
                        async () => setUser(await api("/profile", "patch", f)),
                        "Profile updated",
                      );
                    }}
                  >
                    <p>
                      {user.email} · {user.role}
                    </p>
                    <label>
                      Display name
                      <input
                        name="name"
                        required
                        defaultValue={user.name}
                        maxLength={100}
                      />
                    </label>
                    <button disabled={busy}>Save profile</button>
                  </form>
                }
              />
              {admin && (
                <>
                  <Route path="/admin" element={<Admin {...props} />} />
                  <Route path="/vision" element={<Vision {...props} />} />
                  <Route path="/demand" element={<Demand {...props} />} />
                </>
              )}
              <Route path="*" element={<Navigate to="/" replace />} />
            </Routes>
          </React.Suspense>
        </div>
      </main>
    </div>
  );
}
createRoot(document.getElementById("root")).render(
  <BrowserRouter>
    <App />
  </BrowserRouter>,
);
