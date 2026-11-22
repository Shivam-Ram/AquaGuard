package com.waterleak.waterproject.controller;

import com.waterleak.waterproject.dto.ReportView;
import com.waterleak.waterproject.dto.ZoneView;
import com.waterleak.waterproject.service.AquaguardService;
import com.waterleak.waterproject.service.AquaguardService.DuplicateActiveLeakException;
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

    @PostMapping(value = "/reports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ReportView createReport(@RequestParam String reporterName,
                                   @RequestParam Long zoneId,
                                   @RequestParam String leakType,
                                   @RequestParam String severity,
                                   @RequestParam String description,
                                   @RequestParam(required = false) MultipartFile beforeImage) {
        return service.createReport(reporterName, zoneId, leakType, severity, description, beforeImage);
    }

    @GetMapping("/reports/{trackingCode}")
    public ReportView track(@PathVariable String trackingCode) {
        return service.track(trackingCode);
    }

    @PostMapping("/reports/{trackingCode}/upvote")
    public ReportView upvote(@PathVariable String trackingCode) {
        return service.upvote(trackingCode);
    }

    @ExceptionHandler(DuplicateActiveLeakException.class)
    public ResponseEntity<Map<String, String>> duplicateLeak(DuplicateActiveLeakException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of(
                "message", exception.getMessage(),
                "existingTrackingCode", exception.getTrackingCode()));
    }
}
