package com.waterleak.waterproject.dto;

import java.math.BigDecimal;
import java.util.List;

public record DashboardView(long activeLeaks, long criticalLeaks, BigDecimal totalLitersSaved,
                            double averageResolutionHours, List<BuildingCount> leaksByBuilding,
                            List<SavedByDay> waterSavedOverTime, List<ReportView> activeReports,
                            BigDecimal waterSavedThisWeek, BigDecimal waterSavedThisMonth,
                            BigDecimal waterSavedAllTime, List<TechnicianView> technicians) {
    public record BuildingCount(String building, long count) {}
    public record SavedByDay(String date, BigDecimal litersSaved) {}
}
