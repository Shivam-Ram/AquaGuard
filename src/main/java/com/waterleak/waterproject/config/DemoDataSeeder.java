package com.waterleak.waterproject.config;

import com.waterleak.waterproject.model.*;
import com.waterleak.waterproject.repository.LeakReportRepository;
import com.waterleak.waterproject.repository.LocationZoneRepository;
import com.waterleak.waterproject.repository.UserAccountRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

@Component
public class DemoDataSeeder implements CommandLineRunner {
    private final UserAccountRepository users;
    private final LocationZoneRepository zones;
    private final LeakReportRepository reports;
    private final PasswordEncoder encoder;
    private final boolean enabled;
    private final String adminPassword;
    private final String technicianPassword;

    public DemoDataSeeder(UserAccountRepository users, LocationZoneRepository zones,
                          LeakReportRepository reports, PasswordEncoder encoder,
                          @Value("${aquaguard.seed.enabled:true}") boolean enabled,
                          @Value("${aquaguard.seed.admin-password}") String adminPassword,
                          @Value("${aquaguard.seed.technician-password}") String technicianPassword) {
        this.users = users;
        this.zones = zones;
        this.reports = reports;
        this.encoder = encoder;
        this.enabled = enabled;
        this.adminPassword = adminPassword;
        this.technicianPassword = technicianPassword;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (!enabled) return;

        findOrCreate("admin@aquaguard.local", "Avery Morgan", adminPassword, UserRole.ADMIN, "555-0100");
        UserAccount maya = findOrCreate("maya@aquaguard.local",
                "Maya Chen", technicianPassword, UserRole.TECHNICIAN, "555-0101");
        UserAccount liam = findOrCreate("liam@aquaguard.local",
                "Liam Patel", technicianPassword, UserRole.TECHNICIAN, "555-0102");

        List<LocationZone> locations = zones.findAll();
        if (locations.isEmpty()) {
            locations = zones.saveAll(List.of(
                    new LocationZone("Main Academic Block", "Ground", "East Washroom", 19.2403, 73.1305, "main-academic-east"),
                    new LocationZone("Boys Hostel Wing A", "2nd Floor", "Shared Washroom", 19.2411, 73.1312, "boys-hostel-wing-a"),
                    new LocationZone("Canteen & Kitchen", "Ground", "Dishwashing Area", 19.2398, 73.1311, "canteen-kitchen"),
                    new LocationZone("Library Block", "1st Floor", "Public Washroom", 19.2407, 73.1297, "library-block-washroom"),
                    new LocationZone("Staff Quarters", "Ground", "Service Courtyard", 19.2394, 73.1298, "staff-quarters-courtyard"),
                    new LocationZone("Overhead Tank Terrace", "Terrace", "Storage Tank Outlet", 19.2412, 73.1302, "overhead-tank-terrace")
            ));
        }

        if (reports.count() == 0) {
            seedReports(locations, maya, liam);
        }
    }

    private UserAccount findOrCreate(String email, String name, String password, UserRole role, String phone) {
        return users.findByEmailIgnoreCase(email).orElseGet(
                () -> users.save(new UserAccount(name, email, encoder.encode(password), role, phone)));
    }

    private void seedReports(List<LocationZone> locations, UserAccount maya, UserAccount liam) {
        Instant now = Instant.now();
        List<LeakReport> seeded = new ArrayList<>();
        LeakStatus[] statuses = {
                LeakStatus.REPORTED, LeakStatus.ASSIGNED, LeakStatus.IN_PROGRESS, LeakStatus.RESOLVED,
                LeakStatus.REPORTED, LeakStatus.ASSIGNED, LeakStatus.IN_PROGRESS, LeakStatus.RESOLVED,
                LeakStatus.REPORTED, LeakStatus.ASSIGNED, LeakStatus.RESOLVED, LeakStatus.REPORTED
        };
        LeakType[] types = {
                LeakType.DRIPPING_TAP, LeakType.FLUSH_LEAK, LeakType.BURST_PIPE, LeakType.TANK_OVERFLOW,
                LeakType.OTHER, LeakType.DRIPPING_TAP, LeakType.FLUSH_LEAK, LeakType.BURST_PIPE,
                LeakType.TANK_OVERFLOW, LeakType.OTHER, LeakType.DRIPPING_TAP, LeakType.FLUSH_LEAK
        };
        LeakSeverity[] severities = {
                LeakSeverity.LOW, LeakSeverity.MEDIUM, LeakSeverity.CRITICAL, LeakSeverity.MEDIUM,
                LeakSeverity.LOW, LeakSeverity.MEDIUM, LeakSeverity.LOW, LeakSeverity.CRITICAL,
                LeakSeverity.MEDIUM, LeakSeverity.LOW, LeakSeverity.LOW, LeakSeverity.CRITICAL
        };
        UserAccount[] technicians = {null, maya, liam, maya, null, liam, maya, liam, null, maya, liam, null};
        String[] descriptions = {
                "Slow drip at the cold-water tap.", "Flush valve continues to run after use.",
                "Pipe joint is spraying water near the service room.", "Storage tank float valve is not shutting off.",
                "Water pooling beside the sink base.", "Small but persistent tap leak.",
                "Toilet cistern refills continuously.", "Supply line has a visible split and heavy flow.",
                "Overflow noticed near the tank outlet.", "Damp patch below a pipe fitting.",
                "Tap washer is worn and needs replacement.", "Flush mechanism is leaking into the bowl."
        };
        for (int i = 0; i < statuses.length; i++) {
            LeakStatus status = statuses[i];
            Instant created = now.minus((i % 6 + 1L), ChronoUnit.DAYS);
            Instant resolved = status == LeakStatus.RESOLVED ? created.plus(4 + i, ChronoUnit.HOURS) : null;
            BigDecimal saved = resolved == null ? BigDecimal.ZERO
                    : BigDecimal.valueOf((4 + i) * litersPerHour(types[i])).setScale(2);
            seeded.add(new LeakReport(
                    "WTR-" + (1001 + i), "Campus Reporter " + (i + 1), locations.get(i % locations.size()),
                    types[i], severities[i], litersPerHour(types[i]), descriptions[i], null,
                    status, i % 4, technicians[i], created, resolved, saved));
        }
        reports.saveAll(seeded);
    }

    private double litersPerHour(LeakType type) {
        return switch (type) {
            case DRIPPING_TAP -> 3;
            case BURST_PIPE -> 1500;
            case TANK_OVERFLOW -> 500;
            case FLUSH_LEAK -> 40;
            case OTHER -> 100;
        };
    }
}
