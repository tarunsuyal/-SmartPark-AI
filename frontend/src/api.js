import axios from "axios";
import { useEffect, useState } from "react";

const client = axios.create({ baseURL: "/api", timeout: 75000 });
let csrf;
export async function api(path, method = "get", body) {
  if (method !== "get" && !csrf)
    csrf = (await client.get("/auth/csrf")).data.token;
  try {
    const res = await client({
      url: path,
      method,
      data: body,
      headers: method === "get" ? {} : { "X-CSRF-TOKEN": csrf },
    });
    if (path === "/auth/logout") csrf = null;
    return res.data;
  } catch (e) {
    if (e.response?.status === 403) csrf = null;
    if (e.response?.status === 401 && !path.startsWith("/auth/"))
      window.dispatchEvent(new Event("expired"));
    throw Error(
      e.response?.data?.message ||
        e.response?.data?.error ||
        "Service unavailable. Please try again.",
    );
  }
}
export function useGet(path, version = 0) {
  const [state, set] = useState({});
  useEffect(() => {
    if (!path) {
      set({});
      return;
    }
    let alive = true;
    set((prev) => (prev.path === path ? prev : { path }));
    api(path)
      .then((data) => alive && set({ path, data }))
      .catch((e) => alive && set({ path, error: e.message }));
    return () => {
      alive = false;
    };
  }, [path, version]);
  return state.path === path ? state : {};
}
export const date = (v) =>
  v
    ? new Date(/[Z+]|-\d\d:\d\d$/.test(v) ? v : v + "Z").toLocaleString(
        "en-IN",
        { day: "numeric", month: "short", hour: "numeric", minute: "2-digit" },
      )
    : "—";
export const money = (n) =>
  "₹" + Number(n || 0).toLocaleString("en-IN", { maximumFractionDigits: 2 });
export const title = (s) =>
  s
    .replaceAll("_", " ")
    .toLowerCase()
    .replace(/^./, (v) => v.toUpperCase());
export const fields = (e) => Object.fromEntries(new FormData(e.currentTarget));
