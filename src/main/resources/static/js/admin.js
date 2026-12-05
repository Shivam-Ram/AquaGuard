const adminNotice = document.querySelector("#adminNotice");
const adminMap = L.map("adminMap", { scrollWheelZoom: false }).setView([19.2403, 73.1305], 16);
L.tileLayer("https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png", {
  attribution: "&copy; OpenStreetMap contributors", maxZoom: 19
}).addTo(adminMap);
let reports = [];
let technicians = [];
let zones = [];
let buildingChart;
let savedChart;
const incidentMarkers = L.layerGroup().addTo(adminMap);

function themeColor(name) {
  return getComputedStyle(document.documentElement).getPropertyValue(name).trim();
}

function chartOptions() {
  const text = themeColor("--chart-text");
  const grid = themeColor("--chart-grid");
  return {
    responsive: true, maintainAspectRatio: false,
    plugins: { legend: { labels: { color: text } } },
  scales: {
      x: { ticks: { color: text }, grid: { color: grid } },
      y: { beginAtZero: true, ticks: { color: text }, grid: { color: grid } }
    }
  };
}

function updateChartTheme() {
  const text = themeColor("--chart-text");
  const grid = themeColor("--chart-grid");
  const accent = themeColor("--accent");
  const fill = themeColor("--chart-fill");
  [buildingChart, savedChart].filter(Boolean).forEach(chart => {
    chart.options.scales.x.ticks.color = text;
    chart.options.scales.x.grid.color = grid;
    chart.options.scales.y.ticks.color = text;
    chart.options.scales.y.grid.color = grid;
    if (chart.options.plugins.legend.labels) chart.options.plugins.legend.labels.color = text;
    chart.data.datasets.forEach(dataset => {
      if (chart === buildingChart) dataset.backgroundColor = accent;
      else {
        dataset.borderColor = accent;
        dataset.backgroundColor = fill;
      }
    });
    chart.update("none");
  });
}

function renderRows() {
  const status = document.querySelector("#statusFilter").value;
  const building = document.querySelector("#buildingFilter").value;
  const visible = reports.filter(report => (!status || report.status === status) &&
    (!building || report.locationZone.buildingName === building));
  const actionButtons = report => {
    if (report.status === "REPORTED") {
      return `<button class="button secondary small" data-assign="${report.id}">Assign</button>`;
    }
    if (["ASSIGNED", "IN_PROGRESS", "REDO_REQUIRED"].includes(report.status)) {
      return `<div class="actions"><button class="button secondary small" data-assign="${report.id}">Reassign</button><button class="button ghost small" data-check="${report.id}">Check</button></div>`;
    }
    if (report.status === "PENDING_VERIFICATION") {
      return `<button class="button small review-action" data-check="${report.id}">Check Proof</button>`;
    }
    return `<button class="button ghost small" data-view="${report.id}">View</button>`;
  };
  const statusBadge = report => {
    if (report.status === "PENDING_VERIFICATION") return `<span class="badge needs-review">Needs Review</span>`;
    if (report.status === "REDO_REQUIRED") return `<span class="badge redo-requested">Redo Required</span>`;
    return `<span class="badge ${statusClass(report.status)}">${escapeHtml(statusLabel(report.status))}</span>`;
  };
  document.querySelector("#reportRows").innerHTML = visible.length ? visible.map(report => `
    <tr>
      <td><span class="ticket">${escapeHtml(report.trackingCode)}</span><div class="muted">${report.upvoteCount} supporter${report.upvoteCount === 1 ? "" : "s"}</div></td>
      <td>${escapeHtml(report.locationZone.buildingName)}<div class="muted">${escapeHtml(report.locationZone.floor)} · ${escapeHtml(report.locationZone.zoneName)}</div></td>
      <td>${escapeHtml(statusLabel(report.leakType))}<div class="muted">${Number(report.estimatedLitersPerHour).toLocaleString()} L/hr</div></td>
      <td><span class="badge ${severityClass(report.severity)}">${escapeHtml(report.severity)}</span></td>
      <td>${statusBadge(report)}</td><td>${escapeHtml(formatDate(report.createdAt))}</td>
      <td>${escapeHtml(report.assignedTechnicianName || "Unassigned")}</td>
      <td>${actionButtons(report)}</td>
    </tr>`).join("") : `<tr><td colspan="8" class="muted">No tickets match these filters.</td></tr>`;
  document.querySelectorAll("[data-assign]").forEach(button => button.addEventListener("click", () => openAssign(button.dataset.assign)));
  document.querySelectorAll("[data-check], [data-view]").forEach(button =>
    button.addEventListener("click", () => openInspect(button.dataset.check || button.dataset.view)));
}

function renderMap(activeReports) {
  incidentMarkers.clearLayers();
  activeReports.forEach(report => {
    const color = report.severity === "CRITICAL" ? themeColor("--status-critical")
      : report.severity === "MEDIUM" ? themeColor("--status-medium") : themeColor("--status-low");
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
        backgroundColor: themeColor("--accent"), borderRadius: 7 }]
    },
    options: { ...chartOptions(), plugins: { legend: { display: false } } }
  });
  savedChart = new Chart(document.querySelector("#savedChart"), {
    type: "line",
    data: {
      labels: dashboard.waterSavedOverTime.map(item => new Date(`${item.date}T00:00:00`).toLocaleDateString([], { month: "short", day: "numeric" })),
      datasets: [{ label: "Liters saved", data: dashboard.waterSavedOverTime.map(item => item.litersSaved),
        borderColor: themeColor("--accent"), backgroundColor: themeColor("--chart-fill"), fill: true, tension: .35, pointRadius: 4 }]
    },
    options: chartOptions()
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

function photoMarkup(url, fallback, alt) {
  return url
    ? `<img src="${escapeHtml(url)}" alt="${escapeHtml(alt)}">`
    : `<div class="proof-photo-fallback">${escapeHtml(fallback)}</div>`;
}

function openInspect(reportId) {
  const report = reports.find(item => String(item.id) === String(reportId));
  if (!report) return;
  document.querySelector("#inspectTicketLabel").textContent =
    `${report.trackingCode} · ${report.locationZone.buildingName}`;
  document.querySelector("#inspectMetadata").innerHTML = `
    <div class="inspect-field"><span>Tracking code</span><strong>${escapeHtml(report.trackingCode)}</strong></div>
    <div class="inspect-field"><span>Location</span><strong>${escapeHtml(report.locationZone.buildingName)} · ${escapeHtml(report.locationZone.floor)} · ${escapeHtml(report.locationZone.zoneName)}</strong></div>
    <div class="inspect-field"><span>Leak type</span><strong>${escapeHtml(statusLabel(report.leakType))}</strong></div>
    <div class="inspect-field"><span>Severity</span><strong>${escapeHtml(report.severity)}</strong></div>
    <div class="inspect-field"><span>Estimated flow</span><strong>${Number(report.estimatedLitersPerHour).toLocaleString()} L/hr</strong></div>
    <div class="inspect-field"><span>Supporters</span><strong>${report.upvoteCount}</strong></div>
    <div class="inspect-field"><span>Reporter</span><strong>${escapeHtml(report.reporterName)}</strong></div>
    <div class="inspect-field"><span>Assigned technician</span><strong>${escapeHtml(report.assignedTechnicianName || "Unassigned")}</strong></div>
    <div class="inspect-field"><span>Status</span><strong>${escapeHtml(report.status === "PENDING_VERIFICATION" ? "Needs Review" : statusLabel(report.status))}</strong></div>
    <div class="inspect-field"><span>Reported</span><strong>${escapeHtml(formatDate(report.createdAt))}</strong></div>
    <div class="inspect-field"><span>Resolved</span><strong>${escapeHtml(formatDate(report.resolvedAt))}</strong></div>
    <div class="inspect-field full"><span>Description</span><strong>${escapeHtml(report.description)}</strong></div>
    ${report.reviewNote ? `<div class="inspect-field full"><span>Previous review note</span><strong>${escapeHtml(report.reviewNote)}</strong></div>` : ""}`;
  document.querySelector("#beforePhotoPanel").innerHTML =
    photoMarkup(report.beforeImageUrl, "No before photo was attached.", "Before photo of reported leak");
  const hasAfterImage = typeof report.afterImageUrl === "string" && report.afterImageUrl.trim() !== "";
  document.querySelector("#afterPhotoPanel").innerHTML =
    photoMarkup(hasAfterImage ? report.afterImageUrl : null,
      "No technician proof photo was submitted.", "Technician after-repair proof");

  const decisionControls = document.querySelector("#decisionControls");
  const canDecide = report.status === "PENDING_VERIFICATION"
    || (hasAfterImage && report.status !== "RESOLVED");
  decisionControls.hidden = !hasAfterImage && report.status !== "PENDING_VERIFICATION";
  document.querySelector("#reviewNote").value = "";
  document.querySelector("#approveTicket").disabled = !canDecide;
  document.querySelector("#redoTicket").disabled = !canDecide;
  document.querySelector("#decisionHint").textContent = canDecide
    ? "Review the technician's proof photo above and approve or request a redo."
    : report.status === "PENDING_VERIFICATION"
      ? "The ticket is awaiting review, but no proof photo is attached."
      : "Decision actions become available after proof is submitted for verification.";
  document.querySelector("#inspectNotice").className = "notice";
  document.querySelector("#inspectDialog").showModal();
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
document.querySelector("#closeInspect").addEventListener("click", () => document.querySelector("#inspectDialog").close());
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

document.querySelector("#approveTicket").addEventListener("click", async () => {
  const reportId = document.querySelector("#inspectTicketLabel").textContent.split(" · ")[0];
  const report = reports.find(item => item.trackingCode === reportId);
  if (!report) return;
  const button = document.querySelector("#approveTicket");
  button.disabled = true;
  try {
    await API.request(`/api/admin/reports/${report.id}/approve`,
      API.json("POST", { reviewNote: document.querySelector("#reviewNote").value.trim() || null }));
    document.querySelector("#inspectDialog").close();
    showNotice(adminNotice, `${report.trackingCode} approved and marked resolved.`, "success");
    await loadAdmin();
  } catch (error) {
    showNotice(document.querySelector("#inspectNotice"), error.message, "error");
    button.disabled = false;
  }
});

document.querySelector("#redoTicket").addEventListener("click", async () => {
  const reviewNote = document.querySelector("#reviewNote").value.trim();
  const notice = document.querySelector("#inspectNotice");
  if (!reviewNote) {
    showNotice(notice, "Add a review note so the technician knows what needs to be corrected.", "error");
    document.querySelector("#reviewNote").focus();
    return;
  }
  const trackingCode = document.querySelector("#inspectTicketLabel").textContent.split(" · ")[0];
  const report = reports.find(item => item.trackingCode === trackingCode);
  if (!report) return;
  const button = document.querySelector("#redoTicket");
  button.disabled = true;
  try {
    await API.request(`/api/admin/reports/${report.id}/redo`, API.json("POST", { reviewNote }));
    document.querySelector("#inspectDialog").close();
    showNotice(adminNotice, `${report.trackingCode} returned to the technician for a redo.`, "success");
    await loadAdmin();
  } catch (error) {
    showNotice(notice, error.message, "error");
    button.disabled = false;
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
  const pageBackground = themeColor("--page");
  html2pdf().set({
    margin: [8, 8, 8, 8], filename: "aquaguard-sustainability-audit.pdf",
    image: { type: "jpeg", quality: .96 },
    html2canvas: { scale: 1.4, useCORS: true, backgroundColor: pageBackground },
    jsPDF: { unit: "mm", format: "a4", orientation: "landscape" }
  }).from(document.querySelector("#auditContent")).save();
});

document.addEventListener("aquaguard:themechange", () => {
  updateChartTheme();
  renderMap(reports.filter(report => report.status !== "RESOLVED"));
});

loadAdmin();
