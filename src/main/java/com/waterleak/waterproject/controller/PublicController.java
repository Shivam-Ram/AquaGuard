package com.waterleak.waterproject.controller;

import com.waterleak.waterproject.dto.ReportView;
import com.waterleak.waterproject.dto.ReportDuplicateCheckView;
import com.waterleak.waterproject.dto.ZoneView;
import com.waterleak.waterproject.service.AquaguardService;
import com.waterleak.waterproject.service.AquaguardService.RecentlyResolvedLeakException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class PublicController {
    private final AquaguardService service;

    public PublicController(AquaguardService service) {
        this.service = service;
    }

    @GetMapping("/zones")
    public List<ZoneView> zones() {
        return service.zones();
    }

    @GetMapping("/reports/duplicates")
    public ReportDuplicateCheckView checkReportDuplicates(
            @RequestParam(required = false) Long zoneId,
            @RequestParam(required = false) Long locationZoneId,
            @RequestParam(required = false) String customBuilding,
            @RequestParam(required = false) String customFloor,
            @RequestParam(required = false) String customZone,
            @RequestParam(required = false) Double latitude,
            @RequestParam(required = false) Double longitude,
            @RequestParam String leakType) {
        Long selectedZoneId = selectZoneId(zoneId, locationZoneId);
        return service.checkReportDuplicates(selectedZoneId, customBuilding, customFloor, customZone,
                latitude, longitude, leakType);
    }

    @PostMapping(value = "/reports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ReportView createReport(@RequestParam String reporterName,
                                   @RequestParam(required = false) Long zoneId,
                                   @RequestParam(required = false) Long locationZoneId,
                                   @RequestParam(required = false) String customBuilding,
                                   @RequestParam(required = false) String customFloor,
                                   @RequestParam(required = false) String customZone,
                                   @RequestParam(required = false) Double latitude,
                                   @RequestParam(required = false) Double longitude,
                                   @RequestParam String leakType,
                                   @RequestParam String severity,
                                   @RequestParam String description,
                                   @RequestParam(defaultValue = "false") boolean confirmRecentlyResolved,
                                   @RequestParam(required = false) MultipartFile beforeImage) {
        Long selectedZoneId = selectZoneId(zoneId, locationZoneId);
        return service.createReport(reporterName, selectedZoneId, customBuilding, customFloor, customZone,
                latitude, longitude, leakType, severity, description, confirmRecentlyResolved, beforeImage);
    }

    @GetMapping("/reports/{trackingCode}")
    public ReportView track(@PathVariable String trackingCode) {
        return service.track(trackingCode);
    }

    @PostMapping("/reports/{trackingCode}/upvote")
    public ReportView upvote(@PathVariable String trackingCode) {
        return service.upvote(trackingCode);
    }

    @ExceptionHandler(RecentlyResolvedLeakException.class)
    public ResponseEntity<Map<String, Object>> recentlyResolvedLeak(RecentlyResolvedLeakException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of(
                "message", exception.getMessage(),
                "recentlyResolvedTicket", exception.getRecentlyResolvedTicket()));
    }

    private static Long selectZoneId(Long zoneId, Long locationZoneId) {
        if (zoneId != null && locationZoneId != null && !zoneId.equals(locationZoneId)) {
            throw new org.springframework.web.server.ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "The selected location zone is ambiguous.");
        }
        return locationZoneId == null ? zoneId : locationZoneId;
    }
}
