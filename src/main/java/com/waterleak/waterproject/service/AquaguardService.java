package com.waterleak.waterproject.service;

import com.waterleak.waterproject.dto.*;
import com.waterleak.waterproject.model.*;
import com.waterleak.waterproject.repository.LeakReportRepository;
import com.waterleak.waterproject.repository.LocationZoneRepository;
import com.waterleak.waterproject.repository.UserAccountRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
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
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class AquaguardService {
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
    private final PasswordEncoder passwordEncoder;

    public AquaguardService(LeakReportRepository reports, LocationZoneRepository zones,
                            LocationZoneService locationZoneService, UserAccountRepository users,
                            ImageStorageService images, PasswordEncoder passwordEncoder) {
        this.reports = reports;
        this.zones = zones;
        this.locationZoneService = locationZoneService;
        this.users = users;
        this.images = images;
        this.passwordEncoder = passwordEncoder;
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
                                   boolean confirmRecentlyResolved, MultipartFile image) {
        String name = requiredText(reporterName, "Reporter name", 120);
        String details = requiredText(description, "Description", 2000);
        LocationZoneService.ReportLocation location = locationZoneService.describeForDuplicateCheck(
                zoneId, customBuilding, customFloor, customZone, latitude, longitude);
        LeakType type = parseEnum(LeakType.class, leakTypeValue, "Leak type");
        LeakSeverity severity = parseEnum(LeakSeverity.class, severityValue, "Severity");

        LeakReport existing = findActiveDuplicate(location, type);
        if (existing != null) return mergeIntoExisting(existing, image);

        LeakReport recentlyResolved = findRecentlyResolvedDuplicate(location, type);
        if (recentlyResolved != null && !confirmRecentlyResolved) {
            throw new RecentlyResolvedLeakException(ReportView.from(recentlyResolved));
        }

        LocationZone zone = locationZoneService.resolveForReport(
                zoneId, customBuilding, customFloor, customZone, latitude, longitude);
        existing = findActiveDuplicate(locationOf(zone), type);
        if (existing != null) return mergeIntoExisting(existing, image);

        LeakReport report = new LeakReport(
                newTrackingCode(), name, zone, type, severity, LITERS_PER_HOUR.get(type), details,
                images.store(image), LeakStatus.REPORTED, 0, null, Instant.now(), null, BigDecimal.ZERO);
        return ReportView.from(reports.save(report));
    }

    @Transactional(readOnly = true)
    public ReportDuplicateCheckView checkReportDuplicates(Long zoneId, String customBuilding,
                                                          String customFloor, String customZone,
                                                          Double latitude, Double longitude,
                                                          String leakTypeValue) {
        LocationZoneService.ReportLocation location = locationZoneService.describeForDuplicateCheck(
                zoneId, customBuilding, customFloor, customZone, latitude, longitude);
        LeakType type = parseEnum(LeakType.class, leakTypeValue, "Leak type");
        LeakReport active = findActiveDuplicate(location, type);
        if (active != null) return new ReportDuplicateCheckView(ReportView.from(active), null);
        LeakReport recentlyResolved = findRecentlyResolvedDuplicate(location, type);
        return new ReportDuplicateCheckView(null,
                recentlyResolved == null ? null : ReportView.from(recentlyResolved));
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
        addSupporter(report);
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

    @Transactional
    public void deleteReport(Long reportId) {
        LeakReport report = getReport(reportId);
        String beforeImageUrl = report.getBeforeImageUrl();
        String afterImageUrl = report.getAfterImageUrl();
        images.delete(beforeImageUrl);
        if (!Objects.equals(beforeImageUrl, afterImageUrl)) images.delete(afterImageUrl);
        reports.delete(report);
    }

    @Transactional(readOnly = true)
    public List<TechnicianView> technicians() {
        return users.findAllByRoleOrderByNameAsc(UserRole.TECHNICIAN).stream().map(TechnicianView::from).toList();
    }

    @Transactional
    public TechnicianView createTechnician(String name, String email, String password, String phone) {
        String technicianName = requiredText(name, "Name", 120);
        String technicianEmail = requiredText(email, "Email", 190).toLowerCase(Locale.ROOT);
        String temporaryPassword = requiredText(password, "Password", 100);
        String technicianPhone = phone == null || phone.isBlank() ? null : requiredText(phone, "Phone", 40);
        if (users.existsByEmailIgnoreCase(technicianEmail)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An account with this email already exists.");
        }
        UserAccount technician = users.save(new UserAccount(
                technicianName, technicianEmail, passwordEncoder.encode(temporaryPassword),
                UserRole.TECHNICIAN, technicianPhone));
        return TechnicianView.from(technician);
    }

    @Transactional
    public void deleteTechnician(Long technicianId) {
        UserAccount technician = users.findById(technicianId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Technician not found."));
        if (technician.getRole() != UserRole.TECHNICIAN) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only technician accounts can be deleted.");
        }

        List<LeakReport> assignedReports = reports.findAllByAssignedTechnicianIdOrderByCreatedAtAsc(technicianId);
        for (LeakReport report : assignedReports) {
            report.setAssignedTechnician(null);
            if (report.getStatus() != LeakStatus.RESOLVED) {
                report.setStatus(LeakStatus.REPORTED);
            }
        }
        reports.flush();
        users.delete(technician);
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
    public ReportView resolve(Long reportId, String email, MultipartFile afterImage, MultipartFile beforeImage) {
        if (afterImage == null || afterImage.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An after-photo is required to resolve a ticket.");
        }
        LeakReport report = getAssignedReport(reportId, email);
        if (report.getStatus() != LeakStatus.IN_PROGRESS && report.getStatus() != LeakStatus.REDO_REQUIRED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only in-progress or redo-requested tickets can submit repair proof.");
        }
        String savedAfterImage = images.store(afterImage);
        String savedBeforeImage = images.store(beforeImage);
        if (savedBeforeImage != null) report.setBeforeImageUrl(savedBeforeImage);
        report.setAfterImageUrl(savedAfterImage);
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

    private ReportView mergeIntoExisting(LeakReport report, MultipartFile image) {
        addSupporter(report);
        if ((report.getBeforeImageUrl() == null || report.getBeforeImageUrl().isBlank())
                && image != null && !image.isEmpty()) {
            report.setBeforeImageUrl(images.store(image));
        }
        return ReportView.from(report, true);
    }

    private void addSupporter(LeakReport report) {
        report.setUpvoteCount(report.getUpvoteCount() + 1);
        int supporters = report.getUpvoteCount();
        // The original submission is the first report, while supporters counts confirmations after it.
        int totalReports = supporters + 1;
        if (totalReports >= 5) {
            report.setSeverity(LeakSeverity.CRITICAL);
        } else if (supporters >= 3
                && (report.getSeverity() == LeakSeverity.LOW || report.getSeverity() == LeakSeverity.MEDIUM)) {
            report.setSeverity(LeakSeverity.HIGH);
        }
    }

    private LeakReport findActiveDuplicate(LocationZoneService.ReportLocation location, LeakType type) {
        return reports.findAllByLeakTypeAndStatusNotOrderByCreatedAtDesc(type, LeakStatus.RESOLVED).stream()
                .filter(report -> matchesLocation(report.getLocationZone(), location))
                .findFirst().orElse(null);
    }

    private LeakReport findRecentlyResolvedDuplicate(LocationZoneService.ReportLocation location, LeakType type) {
        Instant since = Instant.now().minus(24, ChronoUnit.HOURS);
        return reports.findAllByLeakTypeAndStatusAndResolvedAtAfterOrderByResolvedAtDesc(
                        type, LeakStatus.RESOLVED, since).stream()
                .filter(report -> matchesLabels(report.getLocationZone(), location))
                .findFirst().orElse(null);
    }

    private static boolean matchesLocation(LocationZone zone, LocationZoneService.ReportLocation location) {
        boolean sameZone = location.zoneId() != null && location.zoneId().equals(zone.getId());
        return sameZone || matchesLabels(zone, location)
                || distanceInMeters(zone.getLatitude(), zone.getLongitude(),
                location.latitude(), location.longitude()) <= 25;
    }

    private static boolean matchesLabels(LocationZone zone, LocationZoneService.ReportLocation location) {
        return normalizeLocation(zone.getBuildingName()).equals(normalizeLocation(location.buildingName()))
                && normalizeFloor(zone.getFloor()).equals(normalizeFloor(location.floor()))
                && normalizeLocation(zone.getZoneName()).equals(normalizeLocation(location.zoneName()));
    }

    private static String normalizeLocation(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private static String normalizeFloor(String value) {
        return normalizeLocation(value).replaceFirst("\\s*floor\\s*$", "").trim();
    }

    private static double distanceInMeters(double latitude1, double longitude1,
                                           double latitude2, double longitude2) {
        double latitudeDistance = Math.toRadians(latitude2 - latitude1);
        double longitudeDistance = Math.toRadians(longitude2 - longitude1);
        double a = Math.sin(latitudeDistance / 2) * Math.sin(latitudeDistance / 2)
                + Math.cos(Math.toRadians(latitude1)) * Math.cos(Math.toRadians(latitude2))
                * Math.sin(longitudeDistance / 2) * Math.sin(longitudeDistance / 2);
        return 6_371_000 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private static LocationZoneService.ReportLocation locationOf(LocationZone zone) {
        return new LocationZoneService.ReportLocation(zone.getId(), zone.getBuildingName(), zone.getFloor(),
                zone.getZoneName(), zone.getLatitude(), zone.getLongitude());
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

        Instant now = Instant.now();
        Instant weekAgo = now.minus(7, java.time.temporal.ChronoUnit.DAYS);
        Instant monthAgo = now.minus(30, java.time.temporal.ChronoUnit.DAYS);
        BigDecimal savedWeek = BigDecimal.ZERO;
        BigDecimal savedMonth = BigDecimal.ZERO;
        BigDecimal savedAll = BigDecimal.ZERO;
        for (LeakReport report : resolved) {
            if (report.getTotalLitersSaved() == null) continue;
            savedAll = savedAll.add(report.getTotalLitersSaved());
            Instant resolvedInstant = report.getResolvedAt() == null ? report.getCreatedAt() : report.getResolvedAt();
            if (resolvedInstant != null && !resolvedInstant.isBefore(weekAgo)) savedWeek = savedWeek.add(report.getTotalLitersSaved());
            if (resolvedInstant != null && !resolvedInstant.isBefore(monthAgo)) savedMonth = savedMonth.add(report.getTotalLitersSaved());
        }

        return new DashboardView(active.size(),
                active.stream().filter(report -> report.getSeverity() == LeakSeverity.CRITICAL).count(),
                saved, averageHours, byBuilding, trend, active.stream().map(ReportView::from).toList(),
                savedWeek, savedMonth, savedAll, technicians());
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
            case HIGH -> 1;
            case MEDIUM -> 2;
            case LOW -> 3;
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

    public static class RecentlyResolvedLeakException extends RuntimeException {
        private final ReportView recentlyResolvedTicket;

        public RecentlyResolvedLeakException(ReportView recentlyResolvedTicket) {
            super("This leak was marked resolved at this location within the past 24 hours.");
            this.recentlyResolvedTicket = recentlyResolvedTicket;
        }

        public ReportView getRecentlyResolvedTicket() {
            return recentlyResolvedTicket;
        }
    }
}
