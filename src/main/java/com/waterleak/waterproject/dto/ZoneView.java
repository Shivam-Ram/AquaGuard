package com.waterleak.waterproject.dto;

import com.waterleak.waterproject.model.LocationZone;

public record ZoneView(Long id, String buildingName, String floor, String zoneName,
                       double latitude, double longitude, String qrCodeSlug) {
    public static ZoneView from(LocationZone zone) {
        return new ZoneView(zone.getId(), zone.getBuildingName(), zone.getFloor(), zone.getZoneName(),
                zone.getLatitude(), zone.getLongitude(), zone.getQrCodeSlug());
    }
}
