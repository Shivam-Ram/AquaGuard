package com.waterleak.waterproject.repository;

import com.waterleak.waterproject.model.LocationZone;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface LocationZoneRepository extends JpaRepository<LocationZone, Long> {
    Optional<LocationZone> findByQrCodeSlug(String qrCodeSlug);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select zone from LocationZone zone where zone.id = :id")
    Optional<LocationZone> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<LocationZone> findFirstByBuildingNameIgnoreCaseAndFloorIgnoreCaseAndZoneNameIgnoreCase(
            String buildingName, String floor, String zoneName);
}
