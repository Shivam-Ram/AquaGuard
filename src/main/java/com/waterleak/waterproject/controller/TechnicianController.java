package com.waterleak.waterproject.controller;

import com.waterleak.waterproject.dto.ReportView;
import com.waterleak.waterproject.service.AquaguardService;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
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
        return service.assignedReports(authentication.getName());
    }

    @PatchMapping("/reports/{reportId}/status")
    public ReportView updateStatus(@PathVariable Long reportId, @RequestBody StatusRequest request,
                                   Authentication authentication) {
        return service.updateStatus(reportId, authentication.getName(), request.status());
    }

    @PostMapping(value = "/reports/{reportId}/resolve", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ReportView resolve(@PathVariable Long reportId,
                              @RequestParam MultipartFile afterImage,
                              Authentication authentication) {
        return service.resolve(reportId, authentication.getName(), afterImage);
    }

    public record StatusRequest(String status) {}
}
