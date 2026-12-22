package com.waterleak.waterproject.service;

import com.waterleak.waterproject.model.LocationZone;
import com.waterleak.waterproject.repository.LocationZoneRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;
import java.util.UUID;

@Service
public class LocationZoneService {
    public static final double CAMPUS_LATITUDE = 19.2403;
    public static final double CAMPUS_LONGITUDE = 73.1305;

    private final LocationZoneRepository zones;

    public LocationZoneService(LocationZoneRepository zones) {
        this.zones = zones;
    }

    @Transactional
    public LocationZone resolveForReport(Long zoneId, String customBuilding, String customFloor,
                                         String customZone, Double latitude, Double longitude) {
        ReportLocation location = describeForDuplicateCheck(
                zoneId, customBuilding, customFloor, customZone, latitude, longitude);
        if (zoneId != null) {
            return zones.findByIdForUpdate(zoneId)
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.BAD_REQUEST, "Choose a valid location zone."));
        }

        return zones.findFirstByBuildingNameIgnoreCaseAndFloorIgnoreCaseAndZoneNameIgnoreCase(
                        location.buildingName(), location.floor(), location.zoneName())
                .orElseGet(() -> zones.save(new LocationZone(
                        location.buildingName(), location.floor(), location.zoneName(),
                        location.latitude(), location.longitude(),
                        newQrCodeSlug(location.buildingName(), location.floor(), location.zoneName()))));
    }

    @Transactional(readOnly = true)
    public ReportLocation describeForDuplicateCheck(Long zoneId, String customBuilding, String customFloor,
                                                    String customZone, Double latitude, Double longitude) {
        boolean hasCustomFields = hasText(customBuilding) || hasText(customFloor) || hasText(customZone)
                || latitude != null || longitude != null;
        if (zoneId != null) {
            if (hasCustomFields) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Choose a predefined zone or provide a custom location, not both.");
            }
            LocationZone zone = zones.findById(zoneId)
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.BAD_REQUEST, "Choose a valid location zone."));
            return new ReportLocation(zone.getId(), zone.getBuildingName(), zone.getFloor(), zone.getZoneName(),
                    zone.getLatitude(), zone.getLongitude());
        }

        String building = requiredText(customBuilding, "Custom building / area name", 120);
        String floor = optionalText(customFloor, "Unspecified", 30);
        String spot = optionalText(customZone, "General area", 120);
        double resolvedLatitude = latitude == null && longitude == null ? CAMPUS_LATITUDE
                : latitude == null ? Double.NaN : latitude;
        double resolvedLongitude = latitude == null && longitude == null ? CAMPUS_LONGITUDE
                : longitude == null ? Double.NaN : longitude;
        if (!Double.isFinite(resolvedLatitude) || !Double.isFinite(resolvedLongitude)
                || resolvedLatitude < -90 || resolvedLatitude > 90
                || resolvedLongitude < -180 || resolvedLongitude > 180) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter valid map coordinates.");
        }

        return new ReportLocation(null, building, floor, spot, resolvedLatitude, resolvedLongitude);
    }

    public record ReportLocation(Long zoneId, String buildingName, String floor, String zoneName,
                                 double latitude, double longitude) {}

    private String newQrCodeSlug(String building, String floor, String spot) {
        String base = (building + "-" + floor + "-" + spot).toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        if (base.isBlank()) base = "custom-location";
        base = base.substring(0, Math.min(base.length(), 80));
        String slug;
        do {
            slug = base + "-" + UUID.randomUUID().toString().substring(0, 8);
        } while (zones.findByQrCodeSlug(slug).isPresent());
        return slug;
    }

    private static String requiredText(String value, String label, int maxLength) {
        if (!hasText(value) || value.trim().length() > maxLength) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    label + " is required and must be at most " + maxLength + " characters.");
        }
        return value.trim();
    }

    private static String optionalText(String value, String fallback, int maxLength) {
        if (!hasText(value)) return fallback;
        if (value.trim().length() > maxLength) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Custom location fields must be at most " + maxLength + " characters.");
        }
        return value.trim();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
