package com.waterleak.waterproject.model;

import jakarta.persistence.*;

@Entity
@Table(name = "location_zones", uniqueConstraints = @UniqueConstraint(columnNames = "qr_code_slug"))
public class LocationZone {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 120)
    private String buildingName;
    @Column(nullable = false, length = 30)
    private String floor;
    @Column(nullable = false, length = 120)
    private String zoneName;
    @Column(nullable = false)
    private double latitude;
    @Column(nullable = false)
    private double longitude;
    @Column(name = "qr_code_slug", nullable = false, length = 100)
    private String qrCodeSlug;

    protected LocationZone() {}

    public LocationZone(String buildingName, String floor, String zoneName, double latitude,
                        double longitude, String qrCodeSlug) {
        this.buildingName = buildingName;
        this.floor = floor;
        this.zoneName = zoneName;
        this.latitude = latitude;
        this.longitude = longitude;
        this.qrCodeSlug = qrCodeSlug;
    }

    public Long getId() { return id; }
    public String getBuildingName() { return buildingName; }
    public String getFloor() { return floor; }
    public String getZoneName() { return zoneName; }
    public double getLatitude() { return latitude; }
    public double getLongitude() { return longitude; }
    public String getQrCodeSlug() { return qrCodeSlug; }
}
