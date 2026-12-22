const adminNotice = document.querySelector("#adminNotice");
initSectionNavigation();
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

function resizeVisibleVisualizations() {
  requestAnimationFrame(() => {
    if (!document.querySelector("#section-map").hidden) adminMap.invalidateSize({ pan: false });
    if (!document.querySelector("#section-distribution").hidden) buildingChart?.resize();
    if (!document.querySelector("#section-conservation").hidden) savedChart?.resize();
  });
}

window.addEventListener("aquaguard:sectionschange", resizeVisibleVisualizations);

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
  const sort = document.querySelector("#sortFilter").value;
  const supporterCount = report => Number(report.upvoteCount ?? 0);
  const severityPriority = { CRITICAL: 0, HIGH: 1, MEDIUM: 2, LOW: 3 };
  const reportTime = report => new Date(report.reportedAt ?? report.createdAt).getTime();
  const newestFirst = (left, right) => reportTime(right) - reportTime(left);
  const visible = reports.filter(report => (status === "ACTIVE"
      ? report.status !== "RESOLVED" : !status || report.status === status) &&
    (!building || report.locationZone.buildingName === building))
    .sort((left, right) => {
      if (sort === "URGENCY") {
        const severityOrder = (severityPriority[left.severity] ?? 4) - (severityPriority[right.severity] ?? 4);
        if (severityOrder) return severityOrder;
        const reportCountOrder = (1 + supporterCount(right)) - (1 + supporterCount(left));
        if (reportCountOrder) return reportCountOrder;
        return newestFirst(left, right);
      }
      if (sort === "OLDEST") return reportTime(left) - reportTime(right);
      if (!status) {
        const leftOpen = left.status !== "RESOLVED";
        const rightOpen = right.status !== "RESOLVED";
        if (leftOpen !== rightOpen) return leftOpen ? -1 : 1;
      }
      return newestFirst(left, right);
    });
  const statusBadge = report => {
    if (report.status === "PENDING_VERIFICATION") return `<span class="badge needs-review">Needs Review</span>`;
    if (report.status === "REDO_REQUIRED") return `<span class="badge redo-requested">Redo Required</span>`;
    return `<span class="badge ${statusClass(report.status)}">${escapeHtml(statusLabel(report.status))}</span>`;
  };
  const primaryAction = report => {
    if (report.status === "REPORTED") {
      return `<button class="button secondary small" data-assign="${report.id}">Assign</button>`;
    }
    if (["ASSIGNED", "IN_PROGRESS", "REDO_REQUIRED"].includes(report.status)) {
      return `<button class="button secondary small" data-assign="${report.id}">Reassign</button><button class="button ghost small" data-check="${report.id}">Check</button>`;
    }
    if (report.status === "PENDING_VERIFICATION") {
      return `<button class="button small review-action" data-check="${report.id}">Check Proof</button>`;
    }
    return `<button class="button ghost small" data-view="${report.id}">View</button>`;
  };
  document.querySelector("#reportRows").innerHTML = visible.length ? visible.map(report => {
    const extraConfirmations = Number(report.upvoteCount ?? 0);
    const totalReports = 1 + extraConfirmations;
    const priorityBoosted = totalReports >= 3 && report.status !== "RESOLVED";
    return `
      <tr>
        <td><span class="ticket">${escapeHtml(report.trackingCode)}</span><div class="${priorityBoosted ? "badge priority-boosted" : "muted report-count"}">${totalReports} report${totalReports === 1 ? "" : "s"}${priorityBoosted ? " · Priority Boosted" : ""}</div></td>
        <td>${escapeHtml(report.locationZone.buildingName)}<div class="muted">${escapeHtml(report.locationZone.floor)} · ${escapeHtml(report.locationZone.zoneName)}</div></td>
        <td>${escapeHtml(statusLabel(report.leakType))}<div class="muted">${Number(report.estimatedLitersPerHour).toLocaleString()} L/hr</div></td>
        <td><span class="badge ${severityClass(report.severity)}">${escapeHtml(report.severity)}</span></td>
        <td>${statusBadge(report)}</td><td>${escapeHtml(formatDate(report.createdAt))}</td>
        <td>${escapeHtml(report.assignedTechnicianName || "Unassigned")}</td>
        <td><div class="actions">${primaryAction(report)}<button class="button ghost small" data-delete="${report.id}">Delete</button></div></td>
      </tr>`;
  }).join("") : `<tr><td colspan="8" class="muted">No tickets match these filters.</td></tr>`;
  document.querySelectorAll("[data-assign]").forEach(button => button.addEventListener("click", () => openAssign(button.dataset.assign)));
  document.querySelectorAll("[data-check], [data-view]").forEach(button =>
    button.addEventListener("click", () => openInspect(button.dataset.check || button.dataset.view)));
  document.querySelectorAll("[data-delete]").forEach(button => button.addEventListener("click", async () => {
    const report = reports.find(item => String(item.id) === button.dataset.delete);
    if (!report) return;
    const message = report.status === "RESOLVED"
      ? "Warning: Deleting a resolved ticket will subtract its saved water from your sustainability KPIs and audit PDF. Continue?"
      : "Delete this ticket permanently?";
    if (!window.confirm(message)) return;
    button.disabled = true;
    try {
      await API.request(`/api/admin/reports/${report.id}`, { method: "DELETE" });
      showNotice(adminNotice, `${report.trackingCode} was deleted.`, "success");
      await loadAdmin();
    } catch (error) {
      showNotice(adminNotice, error.message, "error");
      button.disabled = false;
    }
  }));
}

function renderMap(activeReports) {
  incidentMarkers.clearLayers();
  activeReports.forEach(report => {
    const color = report.severity === "CRITICAL" ? themeColor("--status-critical")
      : ["HIGH", "MEDIUM"].includes(report.severity) ? themeColor("--status-medium") : themeColor("--status-low");
    L.circleMarker([report.locationZone.latitude, report.locationZone.longitude], {
    radius: report.severity === "CRITICAL" ? 11 : report.severity === "HIGH" ? 10 : 8,
    color, fillColor: color, fillOpacity: .78, weight: 2
    }).bindPopup(`<strong>${escapeHtml(report.trackingCode)} · ${escapeHtml(report.severity)}</strong><br>${escapeHtml(report.locationZone.buildingName)}<br>${escapeHtml(statusLabel(report.status))}`)
      .addTo(incidentMarkers);
  });
}

function renderTechnicians() {
  document.querySelector("#technicianList").innerHTML = technicians.length
    ? technicians.map(tech => {
      const activeCount = reports.filter(report =>
        String(report.assignedTechnicianId) === String(tech.id) && report.status !== "RESOLVED").length;
      return `<div class="technician-row">
        <div class="technician-identity"><strong>${escapeHtml(tech.name)}</strong><span>${escapeHtml(tech.email)}</span></div>
        <span class="technician-active-count">${activeCount} active ticket${activeCount === 1 ? "" : "s"}</span>
        <button class="button ghost small" type="button" data-delete-technician="${tech.id}">Delete</button>
      </div>`;
    }).join("")
    : `<p class="muted">No technicians have been added yet.</p>`;
  document.querySelectorAll("[data-delete-technician]").forEach(button => {
    button.addEventListener("click", async () => {
      const tech = technicians.find(item => String(item.id) === button.dataset.deleteTechnician);
      if (!tech || !window.confirm("Remove technician " + tech.name + "? Any open tickets assigned to them will return to Unassigned.")) return;
      button.disabled = true;
      try {
        await API.request(`/api/admin/technicians/${tech.id}`, {
          method: "DELETE",
          credentials: "same-origin"
        });
        showNotice(adminNotice, `${tech.name} was removed. Open tickets returned to Unassigned.`, "success");
        await loadAdmin();
      } catch (error) {
        showNotice(adminNotice, error.message, "error");
        button.disabled = false;
      }
    });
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
  resizeVisibleVisualizations();
}

let waterPeriod = "all";
let latestWaterStats = null;
function renderSavedKpi(stats) {
  latestWaterStats = stats;
  const asLiters = value => {
    const liters = Number(value);
    return Number.isFinite(liters) ? liters : 0;
  };
  const allTime = asLiters(stats.waterSavedAllTime ?? stats.totalLitersSaved);
  const month = asLiters(stats.waterSavedThisMonth);
  const week = asLiters(stats.waterSavedThisWeek);
  const value = waterPeriod === "week" ? week : waterPeriod === "month" ? month : allTime;
  const formattedValue = value.toLocaleString("en-US", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  document.querySelector("#water-saved-value").textContent = `${formattedValue} L`;
  document.querySelector("#water-saved-subtitle").textContent =
    waterPeriod === "week" ? "Last 7 days" : waterPeriod === "month" ? "Last 30 days" : "All-time total";
  document.querySelectorAll(".water-period-btn").forEach(button => {
    const active = button.dataset.period === waterPeriod;
    button.classList.toggle("active", active);
    button.setAttribute("aria-pressed", String(active));
  });
}
function renderDashboard(dashboard) {
  document.querySelector("#activeKpi").textContent = dashboard.activeLeaks;
  document.querySelector("#criticalKpi").textContent = dashboard.criticalLeaks;
  renderSavedKpi(dashboard);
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
  const extraConfirmations = Number(report.upvoteCount ?? 0);
  const totalReports = 1 + extraConfirmations;
  document.querySelector("#inspectTicketLabel").textContent =
    `${report.trackingCode} · ${report.locationZone.buildingName}`;
  document.querySelector("#inspectMetadata").innerHTML = `
    <div class="inspect-field"><span>Tracking code</span><strong>${escapeHtml(report.trackingCode)}</strong></div>
    <div class="inspect-field"><span>Location</span><strong>${escapeHtml(report.locationZone.buildingName)} · ${escapeHtml(report.locationZone.floor)} · ${escapeHtml(report.locationZone.zoneName)}</strong></div>
    <div class="inspect-field"><span>Leak type</span><strong>${escapeHtml(statusLabel(report.leakType))}</strong></div>
    <div class="inspect-field"><span>Severity</span><strong>${escapeHtml(report.severity)}</strong></div>
    <div class="inspect-field"><span>Estimated flow</span><strong>${Number(report.estimatedLitersPerHour).toLocaleString()} L/hr</strong></div>
    <div class="inspect-field"><span>TOTAL REPORTS</span><strong>${totalReports} ${totalReports === 1 ? "report" : "reports"}</strong></div>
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
    const [dashboard, allReports, allZones] = await Promise.all([
      API.request("/api/admin/dashboard"), API.request("/api/admin/reports"), API.request("/api/zones")
    ]);
    reports = allReports;
    technicians = dashboard.technicians || [];
    zones = allZones;
    renderTechnicians();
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

document.querySelectorAll(".water-period-btn").forEach(button => {
  button.addEventListener("click", () => {
    waterPeriod = button.dataset.period;
    if (latestWaterStats) renderSavedKpi(latestWaterStats);
  });
});
document.querySelector("#statusFilter").addEventListener("change", renderRows);
document.querySelector("#buildingFilter").addEventListener("change", renderRows);
document.querySelector("#sortFilter").addEventListener("change", renderRows);
document.querySelector("#closeAssign").addEventListener("click", () => document.querySelector("#assignDialog").close());
document.querySelector("#closeInspect").addEventListener("click", () => document.querySelector("#inspectDialog").close());
document.querySelector("#openTechnicianDialog").addEventListener("click", () => {
  document.querySelector("#technicianDialog").showModal();
});
document.querySelector("#closeTechnicianDialog").addEventListener("click", () => {
  document.querySelector("#technicianDialog").close();
});
document.querySelector("#technicianForm").addEventListener("submit", async event => {
  event.preventDefault();
  const form = event.currentTarget;
  const submitButton = form.querySelector('button[type="submit"]');
  const payload = {
    name: form.querySelector('[name="name"]').value.trim(),
    email: form.querySelector('[name="email"]').value.trim(),
    password: form.querySelector('[name="password"]').value
  };
  submitButton.disabled = true;
  try {
    await API.request("/api/admin/technicians", API.json("POST", payload));
    form.reset();
    document.querySelector("#technicianDialog").close();
    showNotice(adminNotice, `${payload.name} was added as a technician.`, "success");
    await loadAdmin();
  } catch (error) {
    showNotice(adminNotice, error.message, "error");
  } finally {
    submitButton.disabled = false;
  }
});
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
