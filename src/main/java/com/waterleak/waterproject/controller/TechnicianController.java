package com.waterleak.waterproject.controller;

import com.waterleak.waterproject.dto.ReportView;
import com.waterleak.waterproject.service.AquaguardService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/technician")
public class TechnicianController {
    private final AquaguardService service;

    public TechnicianController(AquaguardService service) {
        this.service = service;
    }

    @GetMapping("/reports")
    public List<ReportView> assignedReports(Authentication authentication) {
        return service.assignedReports(authenticatedEmail(authentication));
    }

    @PatchMapping("/reports/{reportId}/status")
    public ReportView updateStatus(@PathVariable Long reportId, @RequestBody StatusRequest request,
                                   Authentication authentication) {
        return service.updateStatus(reportId, authenticatedEmail(authentication), request.status());
    }

    @PostMapping(value = "/reports/{reportId}/resolve", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ReportView resolve(@PathVariable Long reportId,
                              @RequestParam MultipartFile afterImage,
                              @RequestParam(required = false) MultipartFile beforeImage,
                              Authentication authentication) {
        return service.resolve(reportId, authenticatedEmail(authentication), afterImage, beforeImage);
    }

    private static String authenticatedEmail(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
                || authentication.getName() == null || authentication.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Technician authentication is required.");
        }
        return authentication.getName();
    }

    public record StatusRequest(String status) {}
}
