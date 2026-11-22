package com.waterleak.waterproject.repository;

import com.waterleak.waterproject.model.LeakReport;
import com.waterleak.waterproject.model.LeakStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface LeakReportRepository extends JpaRepository<LeakReport, Long> {
    Optional<LeakReport> findByTrackingCodeIgnoreCase(String trackingCode);

    @EntityGraph(attributePaths = {"locationZone", "assignedTechnician"})
    List<LeakReport> findAllByOrderByCreatedAtDesc();

    @EntityGraph(attributePaths = {"locationZone", "assignedTechnician"})
    List<LeakReport> findAllByAssignedTechnicianIdOrderByCreatedAtAsc(Long technicianId);

    @EntityGraph(attributePaths = {"locationZone", "assignedTechnician"})
    Optional<LeakReport> findFirstByLocationZoneIdAndStatusInOrderByCreatedAtDesc(
            Long locationZoneId, List<LeakStatus> statuses);
}
