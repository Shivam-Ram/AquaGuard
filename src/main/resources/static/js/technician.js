const techNotice = document.querySelector("#techNotice");
const ticketList = document.querySelector("#ticketList");
const completedTicketList = document.querySelector("#completedTicketList");
initSectionNavigation();

function ticketMarkup(report) {
  const resolved = report.status === "RESOLVED";
  const inProgress = report.status === "IN_PROGRESS";
  const redoRequested = report.status === "REDO_REQUIRED";
  const pendingVerification = report.status === "PENDING_VERIFICATION";
  const actions = report.status === "ASSIGNED"
    ? `<button class="button" data-start="${report.id}">Start work</button>`
    : inProgress || redoRequested
      ? `<form class="resolve-form" data-resolve="${report.id}">
          ${!report.beforeImageUrl ? `<div class="field"><label for="before-repair-${report.id}">Before Repair Photo (Missing from report) <span class="muted">Optional</span></label><input class="proof" id="before-repair-${report.id}" type="file" name="beforeImage" accept="image/jpeg,image/png,image/webp" capture="environment"></div>` : ""}
          <div class="field"><label for="after-repair-${report.id}">After Repair Photo <span class="required-mark">*</span></label><input class="proof" id="after-repair-${report.id}" type="file" name="afterImage" accept="image/jpeg,image/png,image/webp" capture="environment" required></div>
          <button class="button" type="submit">${redoRequested ? "Submit Fresh Proof" : "Submit Proof for Verification"}</button>
        </form>`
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
      <div class="work-details"><span>${Number(report.estimatedLitersPerHour).toLocaleString()} L/hour estimated</span><span>Reported ${escapeHtml(formatDate(report.createdAt))}</span>${!resolved ? `<span>${report.upvoteCount} confirmations</span>` : ""}</div>
      ${resolved ? `<div class="metric-row" style="max-width:330px"><span class="muted">Water saved</span><strong>${Number(report.totalLitersSaved).toLocaleString()} L</strong></div>` : ""}
      ${report.beforeImageUrl ? `<img src="${escapeHtml(report.beforeImageUrl)}" alt="Reported leak" style="max-width:150px;max-height:120px;object-fit:cover;border-radius:10px;margin-top:12px">` : ""}
    </div><div class="actions">${actions}</div>
  </article>`;
}

async function loadTickets() {
  try {
    const tickets = await API.request("/api/technician/reports");
    const activeTickets = tickets.filter(report => report.status !== "RESOLVED");
    const completedTickets = tickets.filter(report => report.status === "RESOLVED");
    ticketList.innerHTML = activeTickets.length ? activeTickets.map(ticketMarkup).join("")
      : `<article class="card"><h2>All clear</h2><p class="subtle">No tickets are currently assigned to you.</p></article>`;
    completedTicketList.innerHTML = completedTickets.length ? completedTickets.map(ticketMarkup).join("")
      : `<article class="card"><h2>No completed tickets yet</h2><p class="subtle">Resolved work will appear here.</p></article>`;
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
    ticketList.querySelectorAll(".resolve-form").forEach(form => {
      const afterInput = form.querySelector('input[name="afterImage"]');
      const button = form.querySelector('button[type="submit"]');
      let uploading = false;
      afterInput.addEventListener("change", () => {
        if (!uploading && afterInput.files.length > 0) button.disabled = false;
      });
      form.addEventListener("submit", async event => {
        event.preventDefault();
        const originalLabel = button.textContent;
        uploading = true;
        button.disabled = true;
        button.textContent = "Submitting...";
        try {
          const formData = new FormData(form);
          const beforeInput = form.querySelector('input[name="beforeImage"]');
          const beforePhoto = beforeInput && beforeInput.files.length > 0 ? beforeInput.files[0] : null;
          formData.delete("beforeImage");
          if (beforePhoto) formData.append("beforeImage", beforePhoto);
          await API.request(`/api/technician/reports/${form.dataset.resolve}/resolve`, {
            method: "POST", credentials: "same-origin", body: formData
          });
          showNotice(techNotice, "Proof photo submitted. The ticket is now awaiting admin verification.", "success");
          await loadTickets();
        } catch (error) {
          showNotice(techNotice, error.message, "error");
        } finally {
          uploading = false;
          button.disabled = false;
          button.textContent = originalLabel;
        }
      });
    });
  } catch (error) {
    showNotice(techNotice, error.message, "error");
  }
}

document.querySelector("#refreshTickets").addEventListener("click", loadTickets);
loadTickets();
