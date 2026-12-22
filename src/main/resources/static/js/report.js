const litersByType = { DRIPPING_TAP: 3, BURST_PIPE: 1500, TANK_OVERFLOW: 500, FLUSH_LEAK: 40, OTHER: 100 };
const zoneSelect = document.querySelector("#zoneId");
const notice = document.querySelector("#reportNotice");
const trackerNotice = document.querySelector("#trackNotice");
initSectionNavigation();
const customLocationOption = "__custom__";
const campusCenter = { latitude: 19.2403, longitude: 73.1305 };
const customLocationFields = document.querySelector("#customLocationFields");
const customBuilding = document.querySelector("#customBuilding");
const customFloor = document.querySelector("#customFloor");
const customZone = document.querySelector("#customZone");
const customLatitude = document.querySelector("#customLatitude");
const customLongitude = document.querySelector("#customLongitude");
const customCoordinates = document.querySelector("#customCoordinates");
const customControls = [customBuilding, customFloor, customZone, customLatitude, customLongitude,
  document.querySelector("#useGpsLocation")];
const map = L.map("reportMap", { scrollWheelZoom: false }).setView(
  [campusCenter.latitude, campusCenter.longitude], 16);
L.tileLayer("https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png", {
  attribution: "&copy; OpenStreetMap contributors", maxZoom: 19
}).addTo(map);
let allZones = [];
let customMarker = null;
const recentReportsKey = "aquaguard_recent_tickets";

function setPublicView(viewId, { updateUrl = false } = {}) {
  const views = [...document.querySelectorAll("[data-public-view]")];
  if (!views.some(view => view.id === viewId)) return;
  views.forEach(view => { view.hidden = view.id !== viewId; });
  document.querySelectorAll("[data-public-view-tab]").forEach(tab => {
    const active = tab.dataset.publicViewTab === viewId;
    tab.classList.toggle("active", active);
    tab.setAttribute("aria-selected", String(active));
  });
  document.querySelectorAll("#sectionNavDrawer [data-section-link]").forEach(link => {
    if (link.hash === `#${viewId}`) link.setAttribute("aria-current", "location");
    else link.removeAttribute("aria-current");
  });
  if (updateUrl) {
    history.replaceState(null, "", `${location.pathname}${location.search}#${viewId}`);
  }
  if (viewId === "report-view") requestAnimationFrame(() => map.invalidateSize({ pan: false }));
}

document.querySelectorAll("[data-public-view-tab]").forEach(tab => {
  tab.addEventListener("click", event => {
    event.preventDefault();
    setPublicView(tab.dataset.publicViewTab, { updateUrl: true });
  });
});

window.addEventListener("aquaguard:sectionschange", event => {
  if (event.detail.sectionId) {
    document.querySelectorAll("[data-public-view-tab]").forEach(tab => {
      const active = tab.dataset.publicViewTab === event.detail.sectionId;
      tab.classList.toggle("active", active);
      tab.setAttribute("aria-selected", String(active));
    });
  }
});

function walletPointsKey(phoneDigits) {
  return `aquaguard_water_points_${phoneDigits}`;
}

function addWalletPoints(phoneDigits, points) {
  if (!phoneDigits) return;
  const key = walletPointsKey(phoneDigits);
  const savedPoints = Number(localStorage.getItem(key) || 0);
  const total = (Number.isFinite(savedPoints) ? savedPoints : 0) + points;
  localStorage.setItem(key, String(total));
}

function renderWallet(points) {
  document.querySelector("#walletPoints").textContent = points.toLocaleString();
  document.querySelectorAll("[data-coupon]").forEach(button => {
    const minimum = button.dataset.coupon === "AQUA10" ? 100 : 250;
    button.disabled = points < minimum;
    button.textContent = points >= minimum ? "Copy Code" : `Unlock at ${minimum}`;
    button.closest(".coupon-card").classList.toggle("unlocked", points >= minimum);
  });
}

function chooseZone(zone) {
  zoneSelect.value = String(zone.id);
  zoneSelect.dispatchEvent(new Event("change"));
}

function updateCustomCoordinates(latitude, longitude, panToMarker = false) {
  customLatitude.value = latitude.toFixed(6);
  customLongitude.value = longitude.toFixed(6);
  customCoordinates.textContent = `${customLatitude.value}, ${customLongitude.value}`;
  if (!customMarker) {
    customMarker = L.marker([latitude, longitude], { draggable: true, autoPan: true }).addTo(map);
    customMarker.on("dragend", () => {
      const position = customMarker.getLatLng();
      updateCustomCoordinates(position.lat, position.lng);
    });
  } else {
    customMarker.setLatLng([latitude, longitude]);
  }
  customMarker.bindPopup("Custom report pin · drag to adjust this location");
  if (panToMarker) map.flyTo([latitude, longitude], 17);
}

function updateLocationSelection() {
  const isCustom = zoneSelect.value === customLocationOption;
  customLocationFields.hidden = !isCustom;
  customControls.forEach(control => { control.disabled = !isCustom; });
  customBuilding.required = isCustom;
  if (isCustom) {
    const latitude = customLatitude.value === "" ? campusCenter.latitude : Number(customLatitude.value);
    const longitude = customLongitude.value === "" ? campusCenter.longitude : Number(customLongitude.value);
    updateCustomCoordinates(latitude, longitude);
  } else if (customMarker) {
    map.removeLayer(customMarker);
    customMarker = null;
  }
}

zoneSelect.addEventListener("change", updateLocationSelection);
map.on("click", event => {
  if (zoneSelect.value === customLocationOption) {
    updateCustomCoordinates(event.latlng.lat, event.latlng.lng);
  }
});

document.querySelector("#useGpsLocation").addEventListener("click", () => {
  if (!navigator.geolocation) {
    showNotice(notice, "GPS is not available in this browser. The map pin remains at the campus center; click or drag it to set a location.", "error");
    return;
  }
  navigator.geolocation.getCurrentPosition(position => {
    updateCustomCoordinates(position.coords.latitude, position.coords.longitude, true);
    showNotice(notice, "GPS location selected. Drag the pin if you need to adjust it.", "success");
  }, () => {
    showNotice(notice, "Could not read your GPS location. The map pin stays at your last selected position; click or drag it to set a location.", "error");
  }, { enableHighAccuracy: true, timeout: 10000, maximumAge: 60000 });
});

function renderTracker(report, rewardsEarned = false) {
  const progress = [
    { label: "SUBMITTED", statuses: ["REPORTED"] },
    { label: "ASSIGNED", statuses: ["ASSIGNED"] },
    { label: "IN PROGRESS", statuses: ["IN_PROGRESS", "PENDING_VERIFICATION", "REDO_REQUIRED"] },
    { label: "RESOLVED", statuses: ["RESOLVED"] }
  ];
  const current = Math.max(0, progress.findIndex(step => step.statuses.includes(report.status)));
  const currentLabel = statusLabel(report.status);
  const rewardLabel = rewardsEarned ? "+50 points linked" : "Phone-linked rewards";
  const qrUrl = new URL("/", window.location.origin);
  qrUrl.searchParams.set("track", report.trackingCode);
  document.querySelector("#trackingResult").innerHTML = `
    <div class="tracking-bento">
      <article class="card passport-card">
        <div class="passport-header">
          <div class="eyebrow">Digital Leak Report Passport</div>
          <div class="passport-actions"><span class="badge pending-points">${escapeHtml(rewardLabel)}</span><button class="button secondary small" type="button" data-copy-ticket="${escapeHtml(report.trackingCode)}">Copy T.Code</button></div>
        </div>
        <h2 class="passport-code">${escapeHtml(report.trackingCode)}</h2>
        <p class="passport-summary">${escapeHtml(statusLabel(report.leakType))} <span>·</span> <span class="badge ${severityClass(report.severity)}">${escapeHtml(report.severity)}</span></p>
        <div class="passport-location">${escapeHtml(report.locationZone.buildingName)} · ${escapeHtml(report.locationZone.floor)} floor · ${escapeHtml(report.locationZone.zoneName)}</div>
        <div class="passport-steps" aria-label="Ticket status">${progress.map((step, index) =>
          `<span class="passport-step ${index < current ? "complete" : ""} ${index === current ? "current" : ""}">${step.label}</span>`).join("")}</div>
        <div class="passport-facts">
          <div><span>Current status</span><strong>${escapeHtml(currentLabel)}</strong></div>
          <div><span>Assigned team</span><strong>${escapeHtml(report.assignedTechnicianName || "Awaiting assignment")}</strong></div>
          <div><span>Reported</span><strong>${escapeHtml(formatDate(report.createdAt))}</strong></div>
        </div>
        <p class="passport-safety"><strong>Safety note</strong> Keep clear of standing water around electrical fixtures. Alert onsite staff if the leak worsens.</p>
        ${report.afterImageUrl ? `<img class="passport-proof" src="${escapeHtml(report.afterImageUrl)}" alt="Resolution proof">` : ""}
        ${report.status === "RESOLVED" ? `<div class="metric-row"><span class="muted">Water saved</span><strong>${Number(report.totalLitersSaved).toLocaleString()} L</strong></div>` : ""}
      </article>
      <article class="card qr-pass-card">
        <div><div class="eyebrow">Digital ticket pass</div><h2>QR Pass</h2><p class="subtle">Scan to open this report on any device.</p></div>
        <div id="trackingQr" class="tracking-qr" role="img" aria-label="QR code for this tracking ticket"></div>
        <button class="button secondary" type="button" data-download-qr="${escapeHtml(report.trackingCode)}">Download QR (↓)</button>
      </article>
    </div>`;
  const qrContainer = document.querySelector("#trackingQr");
  if (typeof QRCode === "function") {
    new QRCode(qrContainer, {
      text: qrUrl.toString(), width: 184, height: 184,
      colorDark: "#0F172A", colorLight: "#FFFFFF", correctLevel: QRCode.CorrectLevel.M
    });
  } else {
    qrContainer.textContent = "QR code could not be loaded.";
  }
}

function getRecentReports() {
  const saved = localStorage.getItem(recentReportsKey);
  if (!saved) return [];
  const parsed = JSON.parse(saved);
  if (!Array.isArray(parsed)) throw new Error("Recent reports storage has an invalid format.");
  return parsed.filter(item => item && typeof item.trackingCode === "string"
      && typeof item.locationLabel === "string" && typeof item.leakType === "string")
    .slice(0, 10);
}

function renderRecentReports() {
  const list = document.querySelector("#recentReportsList");
  const recent = getRecentReports();
  if (recent.length === 0) {
    list.innerHTML = `<span class="recent-empty">Tickets you submit or upvote will appear here.</span>`;
    return;
  }
  list.innerHTML = recent.map(item => {
    const [building, ...spot] = item.locationLabel.split(" · ");
    const shortLocation = spot.length ? `${building}/${spot[spot.length - 1]}` : building;
    return `<button class="button secondary small recent-report-badge" type="button"
        data-recent-ticket="${escapeHtml(item.trackingCode)}"
        title="${escapeHtml(`${item.locationLabel} · ${item.timestamp || ""}`)}">
      ${escapeHtml(item.trackingCode)} · ${escapeHtml(shortLocation)} (${escapeHtml(statusLabel(item.leakType))})
    </button>`;
  }).join("");
  list.querySelectorAll("[data-recent-ticket]").forEach(button => {
    button.addEventListener("click", () => trackTicket(button.dataset.recentTicket, { scroll: true }));
  });
}

function saveRecentReport(report) {
  const locationLabel = [
    report.locationZone.buildingName,
    report.locationZone.floor,
    report.locationZone.zoneName
  ].join(" · ");
  const entry = {
    trackingCode: report.trackingCode,
    locationLabel,
    leakType: report.leakType,
    severity: report.severity,
    timestamp: new Date().toISOString()
  };
  const recent = getRecentReports().filter(item =>
    item.trackingCode.toUpperCase() !== entry.trackingCode.toUpperCase());
  localStorage.setItem(recentReportsKey, JSON.stringify([entry, ...recent].slice(0, 10)));
  renderRecentReports();
}

function showConfirmation(report, action, phoneDigits) {
  const confirmation = document.querySelector("#reportConfirmation");
  document.querySelector("#confirmationTrackingCode").textContent = report.trackingCode;
  document.querySelector("#confirmationLocation").textContent = [
    report.locationZone.buildingName,
    report.locationZone.floor,
    report.locationZone.zoneName
  ].join(" · ");
  document.querySelector("#confirmationLeakType").textContent = statusLabel(report.leakType);
  const severity = document.querySelector("#confirmationSeverity");
  severity.textContent = report.severity;
  severity.className = `badge ${severityClass(report.severity)}`;
  confirmation.dataset.action = action;
  document.querySelector("#confirmationPoints").textContent = phoneDigits
    ? `+50 Water-Points queued · phone ending ${phoneDigits.slice(-4)}`
    : "Add a phone number to link +50 Water-Points.";
  confirmation.hidden = false;
}

function launchTopConfettiRain() {
  if (typeof confetti !== "function" || window.matchMedia("(prefers-reduced-motion: reduce)").matches) return;

  const duration = 3000;
  const end = Date.now() + duration;
  const colors = ["#0ea5e9", "#06b6d4", "#10b981", "#3b82f6", "#38bdf8", "#ffffff"];
  let lastSpawn = 0;
  function frame(now) {
    if (Date.now() >= end) return;
    if (now - lastSpawn >= 85) {
      lastSpawn = now;
      confetti({
        particleCount: 4,
        angle: 270,
        spread: 35,
        startVelocity: 12 + Math.random() * 10,
        gravity: 0.65 + Math.random() * 0.2,
        drift: -0.8 + Math.random() * 1.6,
        scalar: 0.8 + Math.random() * 0.4,
        ticks: 250 + Math.round(Math.random() * 50),
        origin: { x: Math.random(), y: -0.05 },
        colors,
        zIndex: 9999
      });
    }
    window.requestAnimationFrame(frame);
  }
  window.requestAnimationFrame(frame);
}

async function copyConfirmationValue(value, button, noticeElement = trackerNotice) {
  try {
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(value);
    } else {
      const input = document.createElement("textarea");
      input.value = value;
      input.setAttribute("readonly", "");
      input.style.position = "fixed";
      input.style.opacity = "0";
      document.body.append(input);
      input.select();
      const copied = document.execCommand("copy");
      input.remove();
      if (!copied) throw new Error("Clipboard access is unavailable.");
    }
    const originalLabel = button.dataset.originalLabel || button.textContent;
    button.dataset.originalLabel = originalLabel;
    button.textContent = "Copied!";
    window.setTimeout(() => { button.textContent = originalLabel; }, 1800);
  } catch (error) {
    showNotice(noticeElement, `Could not copy to clipboard: ${error.message}`, "error");
  }
}

async function trackTicket(trackingCode, { updateUrl = true, scroll = false } = {}) {
  const code = trackingCode.trim();
  if (!code) return;
  const input = document.querySelector("#trackingCode");
  input.value = code;
  document.querySelector("#trackingResult").innerHTML = "";
  const confirmation = document.querySelector("#reportConfirmation");
  if (document.querySelector("#confirmationTrackingCode").textContent !== code) {
    confirmation.hidden = true;
  }
  if (updateUrl) {
    history.replaceState(null, "", `/?track=${encodeURIComponent(code)}`);
  }
  try {
    const report = await API.request(`/api/reports/${encodeURIComponent(code)}`);
    renderTracker(report);
    trackerNotice.className = "notice";
  } catch (error) {
    showNotice(trackerNotice, error.message, "error");
  }
  if (scroll) document.querySelector("#track").scrollIntoView({ behavior: "smooth" });
}

function showReportSuccess(report, action, phoneDigits) {
  try {
    saveRecentReport(report);
  } catch (error) {
    showNotice(trackerNotice, `Ticket saved, but recent history could not be updated: ${error.message}`, "error");
  }
  if (phoneDigits) {
    try {
      addWalletPoints(phoneDigits, 50);
    } catch (error) {
      showNotice(document.querySelector("#walletNotice"),
        `Report submitted, but Water-Points could not be saved in this browser: ${error.message}`, "error");
    }
  }
  showConfirmation(report, action, phoneDigits);
  document.querySelector("#trackingCode").value = report.trackingCode;
  renderTracker(report, Boolean(phoneDigits));
}

async function loadZones() {
  allZones = await API.request("/api/zones");
  zoneSelect.innerHTML = `<option value="">Choose a location</option>` + allZones.map(zone =>
    `<option value="${zone.id}">${escapeHtml(zone.buildingName)} · ${escapeHtml(zone.floor)} floor · ${escapeHtml(zone.zoneName)}</option>`
  ).join("") + `<option value="${customLocationOption}">Other / Custom Location (Enter manually or click map)</option>`;
  allZones.forEach(zone => {
    const pin = L.marker([zone.latitude, zone.longitude]).addTo(map);
    pin.bindPopup(`<strong>${escapeHtml(zone.buildingName)}</strong><br>${escapeHtml(zone.floor)} floor · ${escapeHtml(zone.zoneName)}<br><button class="button small" type="button" data-zone="${zone.id}">Choose location</button>`);
    pin.on("popupopen", event => {
      event.popup.getElement().querySelector("[data-zone]").addEventListener("click", () => {
        chooseZone(zone);
        map.closePopup();
      });
    });
  });
  const slug = new URLSearchParams(location.search).get("zone");
  if (slug) {
    const match = allZones.find(zone => zone.qrCodeSlug.toLowerCase() === slug.toLowerCase());
    if (match) {
      chooseZone(match);
      showNotice(notice, `Location filled: ${match.buildingName} · ${match.floor} floor · ${match.zoneName}`, "success");
      document.querySelector("#report").scrollIntoView({ behavior: "smooth" });
    } else {
      showNotice(notice, "This location QR code is not recognized. Choose a location from the list or map.", "error");
    }
  }
}

document.querySelector("#leakType").addEventListener("change", event => {
  const value = litersByType[event.target.value];
  document.querySelector("#estimate").textContent = value ? value.toLocaleString() : "—";
});

document.querySelector("#reportForm").addEventListener("submit", async event => {
  event.preventDefault();
  const submit = document.querySelector("#submitReport");
  const form = event.currentTarget;
  const phoneValue = document.querySelector("#reporterPhone").value.trim();
  const phoneDigits = phoneValue.replace(/\D/g, "");
  if (phoneValue && (phoneDigits.length < 7 || phoneDigits.length > 15)) {
    showNotice(notice, "Enter a valid phone number with 7 to 15 digits, or leave it blank.", "error");
    return;
  }
  const formData = new FormData(form);
  if (zoneSelect.value === customLocationOption) {
    formData.delete("zoneId");
    formData.delete("locationZoneId");
    formData.set("customBuilding", customBuilding.value.trim());
    formData.set("customFloor", customFloor.value.trim());
    formData.set("customZone", customZone.value.trim());
    formData.set("latitude", customLatitude.value);
    formData.set("longitude", customLongitude.value);
  } else {
    formData.delete("locationZoneId");
    formData.set("zoneId", String(zoneSelect.value));
    formData.delete("customBuilding");
    formData.delete("customFloor");
    formData.delete("customZone");
    formData.delete("latitude");
    formData.delete("longitude");
  }
  submit.disabled = true;
  try {
    const duplicateParams = new URLSearchParams();
    ["zoneId", "customBuilding", "customFloor", "customZone", "latitude", "longitude"].forEach(key => {
      const value = formData.get(key);
      if (typeof value === "string" && value.trim()) duplicateParams.set(key, value.trim());
    });
    duplicateParams.set("leakType", String(formData.get("leakType") || ""));
    const duplicateCheck = await API.request(`/api/reports/duplicates?${duplicateParams}`);
    if (duplicateCheck.activeTicket) {
      showNotice(notice,
        `An open ticket already exists (${duplicateCheck.activeTicket.trackingCode}). Submitting will add your report as a supporter.`,
        "info");
    }

    const recentlyResolvedTicket = duplicateCheck.recentlyResolvedTicket;
    if (recentlyResolvedTicket) {
      const confirmed = window.confirm(
        `Marked fixed recently — confirm if leaking again. Ticket ${recentlyResolvedTicket.trackingCode}. Continue only if the leak is still present or has returned?`);
      if (!confirmed) {
        showNotice(notice, "Report not submitted. You can track the recently resolved ticket for updates.", "info");
        return;
      }
      formData.set("confirmRecentlyResolved", "true");
    }

    let response;
    try {
      response = await API.request("/api/reports", { method: "POST", body: formData });
    } catch (error) {
      if (!error.data?.recentlyResolvedTicket) throw error;
      const recentTicket = error.data.recentlyResolvedTicket;
      if (!window.confirm(
        `Marked fixed recently — confirm if leaking again. Ticket ${recentTicket.trackingCode}. Continue only if the leak is still present or has returned?`)) {
        showNotice(notice, "Report not submitted. You can track the recently resolved ticket for updates.", "info");
        return;
      }
      formData.set("confirmRecentlyResolved", "true");
      response = await API.request("/api/reports", { method: "POST", body: formData });
    }
    const merged = response.mergedIntoExisting === true;
    showNotice(notice, merged
      ? `Your report was added to ${response.trackingCode} (${response.supporters} supporters).`
      : `Report submitted. Your tracking code is ${response.trackingCode}.`, "success");
    showReportSuccess(response, merged ? "merged" : "submitted", phoneDigits);
    launchTopConfettiRain();
    form.reset();
    zoneSelect.dispatchEvent(new Event("change"));
    document.querySelector("#estimate").textContent = "—";
  } catch (error) {
    showNotice(notice, error.message, "error");
  } finally {
    submit.disabled = false;
  }
});

document.querySelector("#trackForm").addEventListener("submit", async event => {
  event.preventDefault();
  await trackTicket(document.querySelector("#trackingCode").value);
});

document.querySelector("#pasteTrackingCode").addEventListener("click", async () => {
  try {
    if (!navigator.clipboard?.readText) throw new Error("Clipboard access is unavailable in this browser.");
    const pastedCode = (await navigator.clipboard.readText()).trim();
    if (!pastedCode) throw new Error("The clipboard does not contain a tracking code.");
    document.querySelector("#trackingCode").value = pastedCode;
    document.querySelector("#trackingCode").focus();
  } catch (error) {
    showNotice(trackerNotice, `Could not paste tracking code: ${error.message}`, "error");
  }
});

document.querySelector("#uploadTrackingQr").addEventListener("click", () => {
  document.querySelector("#trackingQrUpload").click();
});

document.querySelector("#trackingQrUpload").addEventListener("change", async event => {
  const file = event.currentTarget.files[0];
  if (!file) return;
  try {
    if (typeof jsQR !== "function") throw new Error("QR image scanning is unavailable.");
    const bitmap = await createImageBitmap(file);
    const canvas = document.createElement("canvas");
    canvas.width = bitmap.width;
    canvas.height = bitmap.height;
    const context = canvas.getContext("2d", { willReadFrequently: true });
    context.drawImage(bitmap, 0, 0);
    bitmap.close();
    const decoded = jsQR(context.getImageData(0, 0, canvas.width, canvas.height).data,
      canvas.width, canvas.height, { inversionAttempts: "attemptBoth" });
    if (!decoded) throw new Error("No QR code was found in that image.");
    let code = decoded.data.trim();
    try {
      code = new URL(code, window.location.origin).searchParams.get("track") || code;
    } catch (error) {
      if (!(error instanceof TypeError)) throw error;
    }
    document.querySelector("#trackingCode").value = code;
    document.querySelector("#trackingCode").focus();
    showNotice(trackerNotice, "QR code scanned. Select Track report to load the ticket.", "success");
  } catch (error) {
    showNotice(trackerNotice, `Could not read QR image: ${error.message}`, "error");
  } finally {
    event.currentTarget.value = "";
  }
});

document.querySelector("#trackNow").addEventListener("click", () => {
  const code = document.querySelector("#confirmationTrackingCode").textContent;
  if (code) {
    setPublicView("track-view", { updateUrl: true });
    trackTicket(code, { scroll: true });
  }
});

document.querySelector("#copyTrackingCode").addEventListener("click", event => {
  const code = document.querySelector("#confirmationTrackingCode").textContent;
  if (code) copyConfirmationValue(code, event.currentTarget);
});

document.querySelector("#copyTrackingLink").addEventListener("click", event => {
  const code = document.querySelector("#confirmationTrackingCode").textContent;
  if (!code) return;
  const url = new URL("/", window.location.origin);
  url.searchParams.set("track", code);
  copyConfirmationValue(url.toString(), event.currentTarget);
});

document.querySelector("#trackingResult").addEventListener("click", event => {
  const copyButton = event.target.closest("[data-copy-ticket]");
  if (copyButton) {
    copyConfirmationValue(copyButton.dataset.copyTicket, copyButton);
    return;
  }
  const downloadButton = event.target.closest("[data-download-qr]");
  if (!downloadButton) return;
  const qrCanvas = document.querySelector("#trackingQr canvas");
  const qrImage = document.querySelector("#trackingQr img");
  const imageUrl = qrCanvas?.toDataURL("image/png") || qrImage?.src;
  if (!imageUrl) {
    showNotice(trackerNotice, "QR image is not ready to download yet.", "error");
    return;
  }
  const link = document.createElement("a");
  link.href = imageUrl;
  link.download = `aquaguard-${downloadButton.dataset.downloadQr}.png`;
  link.click();
});

document.querySelector("#walletForm").addEventListener("submit", event => {
  event.preventDefault();
  const phoneDigits = document.querySelector("#walletPhone").value.replace(/\D/g, "");
  if (phoneDigits.length < 7 || phoneDigits.length > 15) {
    showNotice(document.querySelector("#walletNotice"), "Enter a valid phone number to check your wallet.", "error");
    return;
  }
  try {
    const key = walletPointsKey(phoneDigits);
    const savedPoints = Number(localStorage.getItem(key) || 0);
    const total = Number.isFinite(savedPoints) ? savedPoints : 0;
    renderWallet(total);
    showNotice(document.querySelector("#walletNotice"), total > 0
      ? `Found ${total.toLocaleString()} Water-Points linked to this phone number.`
      : "No reports or Water-Points were found for that phone number.", total > 0 ? "success" : "info");
  } catch (error) {
    showNotice(document.querySelector("#walletNotice"), `Could not load wallet: ${error.message}`, "error");
  }
});

document.querySelector("#walletCoupons").addEventListener("click", event => {
  const button = event.target.closest("[data-coupon]");
  if (button && !button.disabled) copyConfirmationValue(button.dataset.coupon, button,
    document.querySelector("#walletNotice"));
});

document.addEventListener("DOMContentLoaded", () => {
  const initialTrackingCode = new URLSearchParams(window.location.search).get("track");
  const requestedView = location.hash === "#track-view" || initialTrackingCode ? "track-view" : "report-view";
  setPublicView(requestedView);
  try {
    renderRecentReports();
  } catch (error) {
    showNotice(trackerNotice, `Recent reports could not be loaded: ${error.message}`, "error");
  }
  loadZones().catch(error => showNotice(notice, `Locations could not be loaded: ${error.message}`, "error"));
  const trackingCode = initialTrackingCode;
  if (trackingCode) {
    document.querySelector("#trackingCode").value = trackingCode;
    trackTicket(trackingCode, { updateUrl: false, scroll: true });
  }
});
