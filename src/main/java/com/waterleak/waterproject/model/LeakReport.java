package com.waterleak.waterproject.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.math.BigDecimal;

@Entity
@Table(name = "leak_reports", uniqueConstraints = @UniqueConstraint(columnNames = "tracking_code"))
public class LeakReport {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "tracking_code", nullable = false, length = 20)
    private String trackingCode;
    @Column(nullable = false, length = 120)
    private String reporterName;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "location_zone_id", nullable = false)
    private LocationZone locationZone;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private LeakType leakType;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private LeakSeverity severity;
    @Column(nullable = false)
    private double estimatedLitersPerHour;
    @Column(nullable = false, length = 2000)
    private String description;
    @Column(length = 500)
    private String beforeImageUrl;
    @Column(length = 500)
    private String afterImageUrl;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private LeakStatus status;
    @Column(length = 2000)
    private String reviewNote;
    @Column(nullable = false)
    private int upvoteCount;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_technician_id")
    private UserAccount assignedTechnician;
    @Column(nullable = false)
    private Instant createdAt;
    private Instant resolvedAt;
    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal totalLitersSaved;

    protected LeakReport() {}

    public LeakReport(String trackingCode, String reporterName, LocationZone locationZone, LeakType leakType,
                      LeakSeverity severity, double estimatedLitersPerHour, String description,
                      String beforeImageUrl, LeakStatus status, int upvoteCount, UserAccount assignedTechnician,
                      Instant createdAt, Instant resolvedAt, BigDecimal totalLitersSaved) {
        this.trackingCode = trackingCode;
        this.reporterName = reporterName;
        this.locationZone = locationZone;
        this.leakType = leakType;
        this.severity = severity;
        this.estimatedLitersPerHour = estimatedLitersPerHour;
        this.description = description;
        this.beforeImageUrl = beforeImageUrl;
        this.status = status;
        this.upvoteCount = upvoteCount;
        this.assignedTechnician = assignedTechnician;
        this.createdAt = createdAt;
        this.resolvedAt = resolvedAt;
        this.totalLitersSaved = totalLitersSaved == null ? BigDecimal.ZERO : totalLitersSaved;
    }

    public Long getId() { return id; }
    public String getTrackingCode() { return trackingCode; }
    public String getReporterName() { return reporterName; }
    public LocationZone getLocationZone() { return locationZone; }
    public LeakType getLeakType() { return leakType; }
    public LeakSeverity getSeverity() { return severity; }
    public double getEstimatedLitersPerHour() { return estimatedLitersPerHour; }
    public String getDescription() { return description; }
    public String getBeforeImageUrl() { return beforeImageUrl; }
    public String getAfterImageUrl() { return afterImageUrl; }
    public LeakStatus getStatus() { return status; }
    public String getReviewNote() { return reviewNote; }
    public int getUpvoteCount() { return upvoteCount; }
    public UserAccount getAssignedTechnician() { return assignedTechnician; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getResolvedAt() { return resolvedAt; }
    public BigDecimal getTotalLitersSaved() { return totalLitersSaved; }
    public void setStatus(LeakStatus status) { this.status = status; }
    public void setSeverity(LeakSeverity severity) { this.severity = severity; }
    public void setBeforeImageUrl(String beforeImageUrl) { this.beforeImageUrl = beforeImageUrl; }
    public void setReviewNote(String reviewNote) { this.reviewNote = reviewNote; }
    public void setUpvoteCount(int upvoteCount) { this.upvoteCount = upvoteCount; }
    public void setAssignedTechnician(UserAccount assignedTechnician) { this.assignedTechnician = assignedTechnician; }
    public void setAfterImageUrl(String afterImageUrl) { this.afterImageUrl = afterImageUrl; }
    public void setResolvedAt(Instant resolvedAt) { this.resolvedAt = resolvedAt; }
    public void setTotalLitersSaved(BigDecimal totalLitersSaved) { this.totalLitersSaved = totalLitersSaved; }
}
