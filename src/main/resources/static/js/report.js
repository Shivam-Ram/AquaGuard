const litersByType = { DRIPPING_TAP: 3, BURST_PIPE: 1500, TANK_OVERFLOW: 500, FLUSH_LEAK: 40, OTHER: 100 };
const zoneSelect = document.querySelector("#zoneId");
const notice = document.querySelector("#reportNotice");
const trackerNotice = document.querySelector("#trackNotice");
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
    const response = await API.request("/api/reports", { method: "POST", body: formData });
    showNotice(notice, `Report submitted. Your tracking code is ${response.trackingCode}.`, "success");
    document.querySelector("#trackingCode").value = response.trackingCode;
    renderTracker(response);
    document.querySelector("#track").scrollIntoView({ behavior: "smooth" });
    form.reset();
    zoneSelect.dispatchEvent(new Event("change"));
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
