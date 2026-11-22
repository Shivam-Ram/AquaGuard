const adminNotice = document.querySelector("#adminNotice");
const adminMap = L.map("adminMap", { scrollWheelZoom: false }).setView([37.4218, -122.0838], 16);
L.tileLayer("https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png", {
  attribution: "&copy; OpenStreetMap contributors", maxZoom: 19
}).addTo(adminMap);
let reports = [];
let technicians = [];
let zones = [];
let buildingChart;
let savedChart;
const incidentMarkers = L.layerGroup().addTo(adminMap);

const chartOptions = {
  responsive: true, maintainAspectRatio: false,
  plugins: { legend: { labels: { color: "#b3c8bf" } } },
  scales: {
    x: { ticks: { color: "#91aaa0" }, grid: { color: "#203a32" } },
    y: { beginAtZero: true, ticks: { color: "#91aaa0" }, grid: { color: "#203a32" } }
  }
};

function renderRows() {
  const status = document.querySelector("#statusFilter").value;
  const building = document.querySelector("#buildingFilter").value;
  const visible = reports.filter(report => (!status || report.status === status) &&
    (!building || report.locationZone.buildingName === building));
  document.querySelector("#reportRows").innerHTML = visible.length ? visible.map(report => `
    <tr>
      <td><span class="ticket">${escapeHtml(report.trackingCode)}</span><div class="muted">${report.upvoteCount} supporter${report.upvoteCount === 1 ? "" : "s"}</div></td>
      <td>${escapeHtml(report.locationZone.buildingName)}<div class="muted">${escapeHtml(report.locationZone.floor)} · ${escapeHtml(report.locationZone.zoneName)}</div></td>
      <td>${escapeHtml(statusLabel(report.leakType))}<div class="muted">${Number(report.estimatedLitersPerHour).toLocaleString()} L/hr</div></td>
      <td><span class="badge ${severityClass(report.severity)}">${escapeHtml(report.severity)}</span></td>
      <td>${escapeHtml(statusLabel(report.status))}</td><td>${escapeHtml(formatDate(report.createdAt))}</td>
      <td>${escapeHtml(report.assignedTechnicianName || "Unassigned")}</td>
      <td>${report.status !== "RESOLVED" ? `<button class="button secondary small" data-assign="${report.id}">Assign</button>` : "—"}</td>
    </tr>`).join("") : `<tr><td colspan="8" class="muted">No tickets match these filters.</td></tr>`;
  document.querySelectorAll("[data-assign]").forEach(button => button.addEventListener("click", () => openAssign(button.dataset.assign)));
}

function renderMap(activeReports) {
  incidentMarkers.clearLayers();
  activeReports.forEach(report => {
    const color = report.severity === "CRITICAL" ? "#ff7777" : report.severity === "MEDIUM" ? "#ffc971" : "#78e2b2";
    L.circleMarker([report.locationZone.latitude, report.locationZone.longitude], {
      radius: report.severity === "CRITICAL" ? 11 : 8, color, fillColor: color, fillOpacity: .78, weight: 2
    }).bindPopup(`<strong>${escapeHtml(report.trackingCode)} · ${escapeHtml(report.severity)}</strong><br>${escapeHtml(report.locationZone.buildingName)}<br>${escapeHtml(statusLabel(report.status))}`)
      .addTo(incidentMarkers);
  });
}

function renderCharts(dashboard) {
  buildingChart?.destroy();
  savedChart?.destroy();
  buildingChart = new Chart(document.querySelector("#buildingChart"), {
    type: "bar",
    data: {
      labels: dashboard.leaksByBuilding.map(item => item.building),
      datasets: [{ label: "Reported leaks", data: dashboard.leaksByBuilding.map(item => item.count),
        backgroundColor: "#78e2b2", borderRadius: 7 }]
    },
    options: { ...chartOptions, plugins: { legend: { display: false } } }
  });
  savedChart = new Chart(document.querySelector("#savedChart"), {
    type: "line",
    data: {
      labels: dashboard.waterSavedOverTime.map(item => new Date(`${item.date}T00:00:00`).toLocaleDateString([], { month: "short", day: "numeric" })),
      datasets: [{ label: "Liters saved", data: dashboard.waterSavedOverTime.map(item => item.litersSaved),
        borderColor: "#78e2b2", backgroundColor: "#78e2b233", fill: true, tension: .35, pointRadius: 4 }]
    },
    options: chartOptions
  });
}

function renderDashboard(dashboard) {
  document.querySelector("#activeKpi").textContent = dashboard.activeLeaks;
  document.querySelector("#criticalKpi").textContent = dashboard.criticalLeaks;
  document.querySelector("#savedKpi").textContent = `${Number(dashboard.totalLitersSaved).toLocaleString()} L`;
  document.querySelector("#resolutionKpi").textContent = `${Number(dashboard.averageResolutionHours).toFixed(1)} h`;
  renderCharts(dashboard);
  renderMap(dashboard.activeReports);
}

function openAssign(reportId) {
  const report = reports.find(item => String(item.id) === String(reportId));
  document.querySelector("#assignReportId").value = reportId;
  document.querySelector("#assignTicketLabel").textContent = report ? `${report.trackingCode} · ${report.locationZone.buildingName}` : "";
  document.querySelector("#technicianSelect").innerHTML = technicians.map(tech =>
    `<option value="${tech.id}" ${tech.id === report?.assignedTechnicianId ? "selected" : ""}>${escapeHtml(tech.name)} · ${escapeHtml(tech.email)}</option>`).join("");
  document.querySelector("#assignDialog").showModal();
}

async function loadAdmin() {
  try {
    const [dashboard, allReports, team, allZones] = await Promise.all([
      API.request("/api/admin/dashboard"), API.request("/api/admin/reports"),
      API.request("/api/admin/technicians"), API.request("/api/zones")
    ]);
    reports = allReports;
    technicians = team;
    zones = allZones;
    document.querySelector("#buildingFilter").innerHTML = `<option value="">All buildings</option>` +
      [...new Set(reports.map(item => item.locationZone.buildingName))].sort().map(building =>
        `<option>${escapeHtml(building)}</option>`).join("");
    document.querySelector("#qrZone").innerHTML = zones.map(zone =>
      `<option value="${zone.id}">${escapeHtml(zone.buildingName)} · ${escapeHtml(zone.floor)} · ${escapeHtml(zone.zoneName)}</option>`).join("");
    renderDashboard(dashboard);
    renderRows();
  } catch (error) {
    showNotice(adminNotice, error.message, "error");
  }
}

document.querySelector("#statusFilter").addEventListener("change", renderRows);
document.querySelector("#buildingFilter").addEventListener("change", renderRows);
document.querySelector("#closeAssign").addEventListener("click", () => document.querySelector("#assignDialog").close());
document.querySelector("#assignForm").addEventListener("submit", async event => {
  event.preventDefault();
  const reportId = document.querySelector("#assignReportId").value;
  const technicianId = Number(document.querySelector("#technicianSelect").value);
  try {
    await API.request(`/api/admin/reports/${reportId}/assign`, API.json("POST", { technicianId }));
    document.querySelector("#assignDialog").close();
    showNotice(adminNotice, "Technician assignment saved.", "success");
    await loadAdmin();
  } catch (error) {
    showNotice(adminNotice, error.message, "error");
  }
});

document.querySelector("#makeQr").addEventListener("click", () => {
  const zone = zones.find(item => String(item.id) === document.querySelector("#qrZone").value);
  if (!zone) return;
  const card = document.querySelector("#qrCard");
  const qrContainer = document.querySelector("#qrCanvas");
  qrContainer.replaceChildren();
  const target = new URL(`/?zone=${encodeURIComponent(zone.qrCodeSlug)}`, location.origin).toString();
  new QRCode(qrContainer, { text: target, width: 180, height: 180, colorDark: "#11251c", colorLight: "#ffffff" });
  document.querySelector("#qrTitle").textContent = `${zone.buildingName} · ${zone.floor} floor · ${zone.zoneName}`;
  card.hidden = false;
  document.querySelector("#downloadQrPng").disabled = false;
  document.querySelector("#downloadQrPdf").disabled = false;
});

document.querySelector("#downloadQrPng").addEventListener("click", () => {
  const canvas = document.querySelector("#qrCanvas canvas");
  if (!canvas) return;
  const anchor = document.createElement("a");
  anchor.download = `aquaguard-${document.querySelector("#qrZone").value}.png`;
  anchor.href = canvas.toDataURL("image/png");
  anchor.click();
});

document.querySelector("#downloadQrPdf").addEventListener("click", () => {
  html2pdf().set({
    margin: 10, filename: `aquaguard-zone-${document.querySelector("#qrZone").value}.pdf`,
    html2canvas: { scale: 2 }, jsPDF: { format: "a5", orientation: "portrait" }
  }).from(document.querySelector("#qrCard")).save();
});

document.querySelector("#auditButton").addEventListener("click", () => {
  html2pdf().set({
    margin: [8, 8, 8, 8], filename: "aquaguard-sustainability-audit.pdf",
    image: { type: "jpeg", quality: .96 },
    html2canvas: { scale: 1.4, useCORS: true, backgroundColor: "#071311" },
    jsPDF: { unit: "mm", format: "a4", orientation: "landscape" }
  }).from(document.querySelector("#auditContent")).save();
});

loadAdmin();
