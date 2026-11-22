const litersByType = { DRIPPING_TAP: 3, BURST_PIPE: 1500, TANK_OVERFLOW: 500, FLUSH_LEAK: 40, OTHER: 100 };
const zoneSelect = document.querySelector("#zoneId");
const notice = document.querySelector("#reportNotice");
const trackerNotice = document.querySelector("#trackNotice");
const map = L.map("reportMap", { scrollWheelZoom: false }).setView([37.4218, -122.0838], 16);
L.tileLayer("https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png", {
  attribution: "&copy; OpenStreetMap contributors", maxZoom: 19
}).addTo(map);
let allZones = [];

function chooseZone(zone) {
  zoneSelect.value = String(zone.id);
  zoneSelect.dispatchEvent(new Event("change"));
}

function renderTracker(report) {
  const states = ["REPORTED", "ASSIGNED", "IN_PROGRESS", "RESOLVED"];
  const current = states.indexOf(report.status);
  const steps = states.map((status, index) =>
    `<div class="step ${index <= current ? "done" : ""}">${statusLabel(status)}</div>`).join("");
  document.querySelector("#trackingResult").innerHTML = `
    <div class="metric-row"><div><span class="muted">Ticket</span><br><strong class="ticket">${escapeHtml(report.trackingCode)}</strong></div>
      <span class="badge ${severityClass(report.severity)}">${escapeHtml(report.severity)}</span>
        <span class="badge ${statusClass(report.status)}">${escapeHtml(statusLabel(report.status))}</span></div>
    <div class="timeline" aria-label="Ticket status">${steps}</div>
    <div class="subtle">${escapeHtml(report.locationZone.buildingName)} · ${escapeHtml(report.locationZone.floor)} floor · ${escapeHtml(report.locationZone.zoneName)}</div>
    <div class="subtle" style="margin-top:7px">Current status: <strong>${escapeHtml(statusLabel(report.status))}</strong> · Reported ${escapeHtml(formatDate(report.createdAt))}</div>
    ${report.assignedTechnicianName ? `<div class="subtle">Assigned to ${escapeHtml(report.assignedTechnicianName)}</div>` : ""}
    ${report.afterImageUrl ? `<div style="margin-top:12px"><img src="${escapeHtml(report.afterImageUrl)}" alt="Resolution proof" style="max-width:170px;border-radius:10px"></div>` : ""}
    ${report.status === "RESOLVED" ? `<div class="metric-row"><span class="muted">Water saved</span><strong>${Number(report.totalLitersSaved).toLocaleString()} L</strong></div>` : ""}
    <div class="subtle" style="margin-top:10px">Supporters: ${report.upvoteCount}</div>`;
}

async function loadZones() {
  allZones = await API.request("/api/zones");
  zoneSelect.innerHTML = `<option value="">Choose a location</option>` + allZones.map(zone =>
    `<option value="${zone.id}">${escapeHtml(zone.buildingName)} · ${escapeHtml(zone.floor)} floor · ${escapeHtml(zone.zoneName)}</option>`
  ).join("");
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
  submit.disabled = true;
  try {
    const response = await API.request("/api/reports", { method: "POST", body: new FormData(form) });
    showNotice(notice, `Report submitted. Your tracking code is ${response.trackingCode}.`, "success");
    document.querySelector("#trackingCode").value = response.trackingCode;
    renderTracker(response);
    document.querySelector("#track").scrollIntoView({ behavior: "smooth" });
    form.reset();
    document.querySelector("#estimate").textContent = "—";
  } catch (error) {
    if (error.data?.existingTrackingCode && confirm(`An active leak is already reported at this location (${error.data.existingTrackingCode}). Confirm / upvote the existing leak instead?`)) {
      try {
        const existing = await API.request(`/api/reports/${encodeURIComponent(error.data.existingTrackingCode)}/upvote`, { method: "POST" });
        showNotice(notice, `Existing report ${existing.trackingCode} upvoted. Thank you for confirming it.`, "success");
        document.querySelector("#trackingCode").value = existing.trackingCode;
        renderTracker(existing);
      } catch (upvoteError) {
        showNotice(notice, upvoteError.message, "error");
      }
    } else if (!error.data?.existingTrackingCode) {
      showNotice(notice, error.message, "error");
    }
  } finally {
    submit.disabled = false;
  }
});

document.querySelector("#trackForm").addEventListener("submit", async event => {
  event.preventDefault();
  document.querySelector("#trackingResult").innerHTML = "";
  try {
    const code = document.querySelector("#trackingCode").value.trim();
    const report = await API.request(`/api/reports/${encodeURIComponent(code)}`);
    renderTracker(report);
    trackerNotice.className = "notice";
  } catch (error) {
    showNotice(trackerNotice, error.message, "error");
  }
});

loadZones().catch(error => showNotice(notice, `Locations could not be loaded: ${error.message}`, "error"));
