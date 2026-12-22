package com.waterleak.waterproject.dto;

import com.waterleak.waterproject.model.LeakReport;
import java.math.BigDecimal;
import java.time.Instant;

public record ReportView(Long id, String trackingCode, String reporterName, ZoneView locationZone,
                         String leakType, String severity, double estimatedLitersPerHour,
                         String description, String beforeImageUrl, String afterImageUrl, String status,
                         String reviewNote, int upvoteCount, int supporters, boolean mergedIntoExisting,
                         Long assignedTechnicianId, String assignedTechnicianName, Instant createdAt,
                         Instant resolvedAt, BigDecimal totalLitersSaved) {
    public static ReportView from(LeakReport report) {
        return from(report, false);
    }

    public static ReportView from(LeakReport report, boolean mergedIntoExisting) {
        return new ReportView(
                report.getId(), report.getTrackingCode(), report.getReporterName(),
                ZoneView.from(report.getLocationZone()), report.getLeakType().name(),
                report.getSeverity().name(), report.getEstimatedLitersPerHour(),
                report.getDescription(), report.getBeforeImageUrl(), report.getAfterImageUrl(),
                report.getStatus().name(), report.getReviewNote(), report.getUpvoteCount(),
                report.getUpvoteCount(), mergedIntoExisting,
                report.getAssignedTechnician() == null ? null : report.getAssignedTechnician().getId(),
                report.getAssignedTechnician() == null ? null : report.getAssignedTechnician().getName(),
                report.getCreatedAt(), report.getResolvedAt(), report.getTotalLitersSaved());
    }
}
