const techNotice = document.querySelector("#techNotice");
const ticketList = document.querySelector("#ticketList");

function ticketMarkup(report) {
  const resolved = report.status === "RESOLVED";
  const inProgress = report.status === "IN_PROGRESS";
  const redoRequested = report.status === "REDO_REQUIRED";
  const pendingVerification = report.status === "PENDING_VERIFICATION";
  const actions = report.status === "ASSIGNED"
    ? `<button class="button" data-start="${report.id}">Start work</button>`
    : inProgress || redoRequested
      ? `<form class="resolve-form actions" data-resolve="${report.id}"><input class="proof" type="file" name="afterImage" accept="image/jpeg,image/png,image/webp" required aria-label="Resolution proof photo"><button class="button" type="submit">${redoRequested ? "Submit Fresh Proof" : "Submit Proof for Verification"}</button></form>`
      : pendingVerification
        ? `<span class="badge needs-review">Awaiting Admin Verification</span>`
        : resolved ? `<span class="badge resolved">✓ Resolved</span>` : `<span class="badge reported">Awaiting assignment</span>`;
  return `<article class="card work-card">
    <div>
      <div class="actions"><span class="ticket">${escapeHtml(report.trackingCode)}</span><span class="badge ${severityClass(report.severity)}">${escapeHtml(report.severity)}</span>${redoRequested ? `<span class="badge redo-requested">Redo Requested</span>` : `<span class="badge ${pendingVerification ? "needs-review" : statusClass(report.status)}">${escapeHtml(statusLabel(report.status))}</span>`}</div>
      <h2 style="margin-top:11px">${escapeHtml(report.locationZone.buildingName)} · ${escapeHtml(report.locationZone.floor)} floor</h2>
      <div class="subtle">${escapeHtml(report.locationZone.zoneName)} · ${escapeHtml(statusLabel(report.leakType))}</div>
      <p class="subtle">${escapeHtml(report.description)}</p>
      ${redoRequested ? `<div class="redo-feedback"><strong>Admin review note</strong><span>${escapeHtml(report.reviewNote || "Please inspect the issue and submit new proof.")}</span></div>` : ""}
      <div class="work-details"><span>${Number(report.estimatedLitersPerHour).toLocaleString()} L/hour estimated</span><span>Reported ${escapeHtml(formatDate(report.createdAt))}</span><span>${report.upvoteCount} confirmations</span></div>
      ${resolved ? `<div class="metric-row" style="max-width:330px"><span class="muted">Water saved</span><strong>${Number(report.totalLitersSaved).toLocaleString()} L</strong></div>` : ""}
      ${report.beforeImageUrl ? `<img src="${escapeHtml(report.beforeImageUrl)}" alt="Reported leak" style="max-width:150px;max-height:120px;object-fit:cover;border-radius:10px;margin-top:12px">` : ""}
    </div><div class="actions">${actions}</div>
  </article>`;
}

async function loadTickets() {
  try {
    const tickets = await API.request("/api/technician/reports");
    ticketList.innerHTML = tickets.length ? tickets.map(ticketMarkup).join("")
      : `<article class="card"><h2>All clear</h2><p class="subtle">No tickets are currently assigned to you.</p></article>`;
    ticketList.querySelectorAll("[data-start]").forEach(button => button.addEventListener("click", async () => {
      button.disabled = true;
      try {
        await API.request(`/api/technician/reports/${button.dataset.start}/status`, API.json("PATCH", { status: "IN_PROGRESS" }));
        showNotice(techNotice, "Ticket moved to in progress.", "success");
        await loadTickets();
      } catch (error) {
        button.disabled = false;
        showNotice(techNotice, error.message, "error");
      }
    }));
    ticketList.querySelectorAll(".resolve-form").forEach(form => form.addEventListener("submit", async event => {
      event.preventDefault();
      const button = form.querySelector("button");
      button.disabled = true;
      try {
        await API.request(`/api/technician/reports/${form.dataset.resolve}/resolve`, {
          method: "POST", body: new FormData(form)
        });
        showNotice(techNotice, "Proof photo submitted. The ticket is now awaiting admin verification.", "success");
        await loadTickets();
      } catch (error) {
        button.disabled = false;
        showNotice(techNotice, error.message, "error");
      }
    }));
  } catch (error) {
    showNotice(techNotice, error.message, "error");
  }
}

document.querySelector("#refreshTickets").addEventListener("click", loadTickets);
loadTickets();
