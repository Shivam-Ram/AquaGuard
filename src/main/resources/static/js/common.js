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
    const data = contentType.includes("application/json") || contentType.includes("+json")
      ? await response.json() : null;
    if (!response.ok) {
      if (response.status === 401 || response.status === 403) {
        window.location.href = "/login.html";
      }
      const message = data?.message || data?.error || `Request failed (HTTP ${response.status}).`;
      const error = new Error(message);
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

function initSectionNavigation() {
  const toggle = document.querySelector("[data-section-nav-toggle]");
  const drawer = document.querySelector("#sectionNavDrawer");
  const backdrop = document.querySelector("[data-section-nav-backdrop]");
  const closeButton = document.querySelector("[data-section-nav-close]");
  if (!toggle || !drawer || !backdrop || !closeButton) return;

  const viewSwitcher = drawer.hasAttribute("data-section-view-switcher");
  const links = [...drawer.querySelectorAll("[data-section-link]")];
  const targets = links.map(link => document.getElementById(link.hash.slice(1))).filter(Boolean);

  function setActiveSection(id, allSections = false) {
    links.forEach(link => {
      const active = allSections
        ? link.hasAttribute("data-section-all")
        : !link.hasAttribute("data-section-all") && link.hash === `#${id}`;
      if (active) link.setAttribute("aria-current", "location");
      else link.removeAttribute("aria-current");
    });
  }

  function closeDrawer(restoreFocus = true) {
    toggle.setAttribute("aria-expanded", "false");
    drawer.setAttribute("aria-hidden", "true");
    drawer.inert = true;
    drawer.classList.remove("open");
    backdrop.hidden = true;
    if (restoreFocus) toggle.focus();
  }

  function openDrawer() {
    toggle.setAttribute("aria-expanded", "true");
    drawer.setAttribute("aria-hidden", "false");
    drawer.inert = false;
    drawer.classList.add("open");
    backdrop.hidden = false;
    closeButton.focus();
  }

  toggle.addEventListener("click", openDrawer);
  closeButton.addEventListener("click", () => closeDrawer());
  backdrop.addEventListener("click", () => closeDrawer());
  document.addEventListener("keydown", event => {
    if (event.key === "Escape" && toggle.getAttribute("aria-expanded") === "true") {
      closeDrawer();
    }
  });
  links.forEach(link => link.addEventListener("click", event => {
    if (viewSwitcher) {
      event.preventDefault();
      const allSections = link.hasAttribute("data-section-all");
      const target = allSections ? null : document.getElementById(link.hash.slice(1));
      if (!allSections && !target) {
        closeDrawer();
        return;
      }
      targets.forEach(section => {
        section.hidden = !allSections && section !== target;
      });
      setActiveSection(target?.id, allSections);
      history.replaceState(null, "", `${location.pathname}${location.search}${link.hash}`);
      closeDrawer(allSections);
      if (target) {
        window.scrollTo({ top: 0, behavior: "smooth" });
        target.focus({ preventScroll: true });
      }
      window.dispatchEvent(new CustomEvent("aquaguard:sectionschange", {
        detail: { sectionId: target?.id || null, all: allSections }
      }));
      return;
    }

    const target = document.getElementById(link.hash.slice(1));
    if (!target) {
      closeDrawer();
      return;
    }
    event.preventDefault();
    history.replaceState(null, "", `${location.pathname}${location.search}${link.hash}`);
    setActiveSection(target.id);
    target.scrollIntoView({ behavior: "smooth", block: "start" });
    closeDrawer(false);
    target.focus({ preventScroll: true });
  }));

  if (viewSwitcher) return;

  let scrollPending = false;
  function updateActiveSection() {
    scrollPending = false;
    const threshold = window.scrollY + 100;
    let activeTarget = targets[0];
    targets.forEach(target => {
      if (target.getBoundingClientRect().top + window.scrollY <= threshold) activeTarget = target;
    });
    if (activeTarget) setActiveSection(activeTarget.id);
  }
  function scheduleActiveSectionUpdate() {
    if (scrollPending) return;
    scrollPending = true;
    window.requestAnimationFrame(updateActiveSection);
  }
  window.addEventListener("scroll", scheduleActiveSectionUpdate, { passive: true });
  window.addEventListener("resize", scheduleActiveSectionUpdate);
  updateActiveSection();
}
