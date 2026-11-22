const API = {
  async request(url, options = {}) {
    const requestOptions = { credentials: "same-origin", ...options };
    const method = String(requestOptions.method || "GET").toUpperCase();
    if (["POST", "PUT", "PATCH", "DELETE"].includes(method)) {
      const token = readCookie("XSRF-TOKEN");
      if (token) {
        requestOptions.headers = new Headers(requestOptions.headers || {});
        requestOptions.headers.set("X-XSRF-TOKEN", token);
      }
    }
    const response = await fetch(url, requestOptions);
    const contentType = response.headers.get("content-type") || "";
    const data = contentType.includes("application/json") ? await response.json() : null;
    if (!response.ok) {
      if (response.status === 401 || response.status === 403) {
        window.location.href = "/login.html";
      }
      const error = new Error(data?.message || response.statusText || "The request could not be completed.");
      error.data = data;
      throw error;
    }
    return data;
  },
  json(method, body) {
    return { method, headers: { "Content-Type": "application/json" }, body: JSON.stringify(body) };
  }
};

const THEME_STORAGE_KEY = "aquaguard-theme";

function applyTheme(theme, persist = false) {
  const activeTheme = theme === "dark" ? "dark" : "light";
  document.documentElement.dataset.theme = activeTheme;
  if (persist) localStorage.setItem(THEME_STORAGE_KEY, activeTheme);
  document.querySelector('meta[name="theme-color"]')?.setAttribute(
    "content", activeTheme === "dark" ? "#0B192C" : "#F0F7FF");
  document.querySelectorAll("[data-theme-toggle]").forEach(button => {
    const darkMode = activeTheme === "dark";
    button.setAttribute("aria-pressed", String(darkMode));
    button.setAttribute("aria-label", `Switch to ${darkMode ? "light" : "dark"} mode`);
    button.querySelector(".theme-toggle-icon").textContent = darkMode ? "☀" : "☾";
    button.querySelector(".theme-toggle-label").textContent = darkMode ? "Light mode" : "Dark mode";
  });
  if (persist) {
    document.dispatchEvent(new CustomEvent("aquaguard:themechange", { detail: { theme: activeTheme } }));
  }
}

applyTheme(localStorage.getItem(THEME_STORAGE_KEY) || "light");
document.querySelectorAll("[data-theme-toggle]").forEach(button => {
  button.addEventListener("click", () => {
    const nextTheme = document.documentElement.dataset.theme === "dark" ? "light" : "dark";
    applyTheme(nextTheme, true);
  });
});

function readCookie(name) {
  const entry = document.cookie.split("; ").find(value => value.startsWith(`${name}=`));
  return entry ? decodeURIComponent(entry.slice(name.length + 1)) : null;
}

document.querySelectorAll('form[method="post"]').forEach(form => {
  const token = readCookie("XSRF-TOKEN");
  if (!token) return;
  const input = document.createElement("input");
  input.type = "hidden";
  input.name = "_csrf";
  input.value = token;
  form.append(input);
});

function showNotice(element, message, kind = "info") {
  element.textContent = message;
  element.className = `notice show ${kind}`;
}

function escapeHtml(value = "") {
  return String(value).replace(/[&<>"']/g, char => ({
    "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;"
  })[char]);
}

function formatDate(value) {
  return value ? new Date(value).toLocaleString([], { dateStyle: "medium", timeStyle: "short" }) : "—";
}

function severityClass(value) {
  return String(value || "").toLowerCase();
}

function statusLabel(status) {
  return String(status || "").replaceAll("_", " ");
}

function statusClass(status) {
  return String(status || "").toLowerCase();
}
