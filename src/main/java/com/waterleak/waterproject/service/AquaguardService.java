package com.waterleak.waterproject.service;

import com.waterleak.waterproject.dto.*;
import com.waterleak.waterproject.model.*;
import com.waterleak.waterproject.repository.LeakReportRepository;
import com.waterleak.waterproject.repository.LocationZoneRepository;
import com.waterleak.waterproject.repository.UserAccountRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class AquaguardService {
    private static final List<LeakStatus> ACTIVE_STATUSES =
            List.of(LeakStatus.REPORTED, LeakStatus.ASSIGNED, LeakStatus.IN_PROGRESS,
                    LeakStatus.PENDING_VERIFICATION, LeakStatus.REDO_REQUIRED);
    private static final Map<LeakType, Double> LITERS_PER_HOUR = Map.of(
            LeakType.DRIPPING_TAP, 3.0,
            LeakType.BURST_PIPE, 1500.0,
            LeakType.TANK_OVERFLOW, 500.0,
            LeakType.FLUSH_LEAK, 40.0,
            LeakType.OTHER, 100.0);
    private final LeakReportRepository reports;
    private final LocationZoneRepository zones;
    private final LocationZoneService locationZoneService;
    private final UserAccountRepository users;
    private final ImageStorageService images;

    public AquaguardService(LeakReportRepository reports, LocationZoneRepository zones,
                            LocationZoneService locationZoneService, UserAccountRepository users,
                            ImageStorageService images) {
        this.reports = reports;
        this.zones = zones;
        this.locationZoneService = locationZoneService;
        this.users = users;
        this.images = images;
    }

    @Transactional(readOnly = true)
    public List<ZoneView> zones() {
        return zones.findAll().stream()
                .sorted(Comparator.comparing(LocationZone::getBuildingName).thenComparing(LocationZone::getZoneName))
                .map(ZoneView::from).toList();
    }

    @Transactional
    public ReportView createReport(String reporterName, Long zoneId, String customBuilding,
                                   String customFloor, String customZone, Double latitude, Double longitude,
                                   String leakTypeValue, String severityValue, String description,
                                   MultipartFile image) {
        String name = requiredText(reporterName, "Reporter name", 120);
        String details = requiredText(description, "Description", 2000);
        LocationZone zone = locationZoneService.resolveForReport(
                zoneId, customBuilding, customFloor, customZone, latitude, longitude);
        LeakType type = parseEnum(LeakType.class, leakTypeValue, "Leak type");
        LeakSeverity severity = parseEnum(LeakSeverity.class, severityValue, "Severity");

        reports.findFirstByLocationZoneIdAndStatusInOrderByCreatedAtDesc(zone.getId(), ACTIVE_STATUSES)
                .ifPresent(existing -> {
                    throw new DuplicateActiveLeakException(existing.getTrackingCode());
                });

        LeakReport report = new LeakReport(
                newTrackingCode(), name, zone, type, severity, LITERS_PER_HOUR.get(type), details,
                images.store(image), LeakStatus.REPORTED, 0, null, Instant.now(), null, BigDecimal.ZERO);
        return ReportView.from(reports.save(report));
    }

    @Transactional(readOnly = true)
    public ReportView track(String trackingCode) {
        return ReportView.from(reports.findByTrackingCodeIgnoreCase(trackingCode.trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ticket not found.")));
    }

    @Transactional
    public ReportView upvote(String trackingCode) {
        LeakReport report = reports.findByTrackingCodeIgnoreCase(trackingCode.trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ticket not found."));
        if (report.getStatus() == LeakStatus.RESOLVED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Resolved tickets cannot be upvoted.");
        }
        report.setUpvoteCount(report.getUpvoteCount() + 1);
        return ReportView.from(report);
    }

    @Transactional(readOnly = true)
    public List<ReportView> adminReports(String status, String building) {
        return reports.findAllByOrderByCreatedAtDesc().stream()
                .filter(report -> status == null || status.isBlank() || report.getStatus().name().equals(status))
                .filter(report -> building == null || building.isBlank()
                        || report.getLocationZone().getBuildingName().equalsIgnoreCase(building))
                .map(ReportView::from).toList();
    }

    @Transactional(readOnly = true)
    public List<TechnicianView> technicians() {
        return users.findAllByRoleOrderByNameAsc(UserRole.TECHNICIAN).stream().map(TechnicianView::from).toList();
    }

    @Transactional
    public ReportView assign(Long reportId, Long technicianId) {
        LeakReport report = getReport(reportId);
        if (report.getStatus() == LeakStatus.RESOLVED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Resolved tickets cannot be reassigned.");
        }
        UserAccount technician = users.findById(technicianId)
                .filter(user -> user.getRole() == UserRole.TECHNICIAN)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a valid technician."));
        report.setAssignedTechnician(technician);
        report.setStatus(LeakStatus.ASSIGNED);
        return ReportView.from(report);
    }

    @Transactional(readOnly = true)
    public List<ReportView> assignedReports(String email) {
        UserAccount technician = userByEmail(email);
        List<LeakReport> assigned = reports.findAllByAssignedTechnicianIdOrderByCreatedAtAsc(technician.getId());
        return assigned.stream()
                .sorted(Comparator.comparingInt((LeakReport report) ->
                                report.getStatus() == LeakStatus.REDO_REQUIRED ? 0 : 1)
                        .thenComparingInt(report -> severityPriority(report.getSeverity()))
                        .thenComparing(LeakReport::getCreatedAt))
                .map(ReportView::from).toList();
    }

    @Transactional
    public ReportView updateStatus(Long reportId, String email, String statusValue) {
        LeakReport report = getAssignedReport(reportId, email);
        LeakStatus status = parseEnum(LeakStatus.class, statusValue, "Status");
        if (status != LeakStatus.IN_PROGRESS || report.getStatus() != LeakStatus.ASSIGNED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only assigned tickets can be moved to in progress.");
        }
        report.setStatus(LeakStatus.IN_PROGRESS);
        return ReportView.from(report);
    }

    @Transactional
    public ReportView resolve(Long reportId, String email, MultipartFile afterImage) {
        if (afterImage == null || afterImage.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An after-photo is required to resolve a ticket.");
        }
        LeakReport report = getAssignedReport(reportId, email);
        if (report.getStatus() != LeakStatus.IN_PROGRESS && report.getStatus() != LeakStatus.REDO_REQUIRED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only in-progress or redo-requested tickets can submit repair proof.");
        }
        String savedImage = images.store(afterImage);
        report.setAfterImageUrl(savedImage);
        report.setResolvedAt(null);
        report.setTotalLitersSaved(BigDecimal.ZERO);
        report.setReviewNote(null);
        report.setStatus(LeakStatus.PENDING_VERIFICATION);
        return ReportView.from(report);
    }

    @Transactional
    public ReportView approve(Long reportId, String reviewNote) {
        LeakReport report = getReport(reportId);
        if (!isReviewable(report)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only tickets awaiting verification or with an active proof can be approved.");
        }
        String note = reviewNote == null ? null : reviewNote.trim();
        if (note != null && note.length() > 2000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Review notes must be at most 2000 characters.");
        }
        Instant resolvedAt = Instant.now();
        double openHours = Math.max(0,
                Duration.between(report.getCreatedAt(), resolvedAt).toMillis() / 3_600_000d);
        BigDecimal savedLiters = BigDecimal.valueOf(openHours * report.getEstimatedLitersPerHour())
                .setScale(2, RoundingMode.HALF_UP);
        report.setReviewNote(note == null || note.isBlank() ? null : note);
        report.setResolvedAt(resolvedAt);
        report.setTotalLitersSaved(savedLiters);
        report.setStatus(LeakStatus.RESOLVED);
        return ReportView.from(report);
    }

    @Transactional
    public ReportView requestRedo(Long reportId, String reviewNote) {
        LeakReport report = getReport(reportId);
        if (!isReviewable(report)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only tickets awaiting verification or with an active proof can be returned for redo.");
        }
        String note = requiredText(reviewNote, "Review note", 2000);
        report.setReviewNote(note);
        report.setResolvedAt(null);
        report.setTotalLitersSaved(BigDecimal.ZERO);
        report.setStatus(LeakStatus.REDO_REQUIRED);
        return ReportView.from(report);
    }

    private static boolean isReviewable(LeakReport report) {
        return report.getStatus() == LeakStatus.PENDING_VERIFICATION
                || (report.getAfterImageUrl() != null && !report.getAfterImageUrl().isBlank()
                && report.getStatus() != LeakStatus.RESOLVED);
    }

    @Transactional(readOnly = true)
    public DashboardView dashboard() {
        List<LeakReport> all = reports.findAllByOrderByCreatedAtDesc();
        List<LeakReport> active = all.stream().filter(report -> report.getStatus() != LeakStatus.RESOLVED).toList();
        BigDecimal saved = all.stream().map(LeakReport::getTotalLitersSaved)
                .filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<LeakReport> resolved = all.stream().filter(report -> report.getResolvedAt() != null).toList();
        double averageHours = resolved.isEmpty() ? 0 : resolved.stream()
                .mapToLong(report -> Duration.between(report.getCreatedAt(), report.getResolvedAt()).toMillis()).average()
                .orElse(0) / 3_600_000d;

        Map<String, Long> buildingCounts = all.stream().collect(Collectors.groupingBy(
                report -> report.getLocationZone().getBuildingName(), TreeMap::new, Collectors.counting()));
        List<DashboardView.BuildingCount> byBuilding = buildingCounts.entrySet().stream()
                .map(entry -> new DashboardView.BuildingCount(entry.getKey(), entry.getValue())).toList();

        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        Map<LocalDate, BigDecimal> savedByDay = new TreeMap<>();
        for (int day = 6; day >= 0; day--) savedByDay.put(today.minusDays(day), BigDecimal.ZERO);
        for (LeakReport report : resolved) {
            LocalDate date = report.getResolvedAt().atZone(ZoneOffset.UTC).toLocalDate();
            if (savedByDay.containsKey(date)) savedByDay.merge(date, report.getTotalLitersSaved(), BigDecimal::add);
        }
        List<DashboardView.SavedByDay> trend = savedByDay.entrySet().stream()
                .map(entry -> new DashboardView.SavedByDay(entry.getKey().toString(), entry.getValue())).toList();

        return new DashboardView(active.size(),
                active.stream().filter(report -> report.getSeverity() == LeakSeverity.CRITICAL).count(),
                saved, averageHours, byBuilding, trend, active.stream().map(ReportView::from).toList());
    }

    private LeakReport getReport(Long id) {
        return reports.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ticket not found."));
    }

    private LeakReport getAssignedReport(Long id, String email) {
        UserAccount technician = userByEmail(email);
        LeakReport report = getReport(id);
        if (report.getAssignedTechnician() == null || !report.getAssignedTechnician().getId().equals(technician.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This ticket is not assigned to your account.");
        }
        return report;
    }

    private UserAccount userByEmail(String email) {
        return users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Account not found."));
    }

    private String newTrackingCode() {
        return "WTR-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
    }

    private static int severityPriority(LeakSeverity severity) {
        return switch (severity) {
            case CRITICAL -> 0;
            case MEDIUM -> 1;
            case LOW -> 2;
        };
    }

    private static String requiredText(String value, String label, int maxLength) {
        if (value == null || value.isBlank() || value.trim().length() > maxLength) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, label + " is required and must be at most " + maxLength + " characters.");
        }
        return value.trim();
    }

    private static <T extends Enum<T>> T parseEnum(Class<T> type, String value, String label) {
        try {
            return Enum.valueOf(type, value == null ? "" : value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a valid " + label.toLowerCase(Locale.ROOT) + ".");
        }
    }

    public static class DuplicateActiveLeakException extends RuntimeException {
        private final String trackingCode;
        public DuplicateActiveLeakException(String trackingCode) {
            super("An active leak already exists at this location.");
            this.trackingCode = trackingCode;
        }
        public String getTrackingCode() { return trackingCode; }
    }
}
