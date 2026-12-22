package com.waterleak.waterproject.controller;

import com.waterleak.waterproject.dto.DashboardView;
import com.waterleak.waterproject.dto.ReportView;
import com.waterleak.waterproject.dto.TechnicianView;
import com.waterleak.waterproject.service.AquaguardService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private final AquaguardService service;

    public AdminController(AquaguardService service) {
        this.service = service;
    }

    @GetMapping("/dashboard")
    public DashboardView dashboard() {
        return service.dashboard();
    }

    @GetMapping("/reports")
    public List<ReportView> reports(@RequestParam(required = false) String status,
                                    @RequestParam(required = false) String building) {
        return service.adminReports(status, building);
    }

    @GetMapping("/technicians")
    public List<TechnicianView> technicians() {
        return service.technicians();
    }

    @PostMapping("/technicians")
    @ResponseStatus(HttpStatus.CREATED)
    public TechnicianView createTechnician(@Valid @RequestBody CreateTechnicianRequest request) {
        return service.createTechnician(
                request.name(), request.email(), request.password(), request.phone());
    }

    @DeleteMapping("/technicians/{technicianId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteTechnician(@PathVariable Long technicianId) {
        service.deleteTechnician(technicianId);
    }

    @PostMapping("/reports/{reportId}/assign")
    public ReportView assign(@PathVariable Long reportId, @RequestBody AssignRequest request) {
        return service.assign(reportId, request.technicianId());
    }

    @PostMapping("/reports/{reportId}/approve")
    public ReportView approve(@PathVariable Long reportId, @RequestBody(required = false) ReviewRequest request) {
        return service.approve(reportId, request == null ? null : request.reviewNote());
    }

    @PostMapping("/reports/{reportId}/redo")
    public ReportView requestRedo(@PathVariable Long reportId, @RequestBody ReviewRequest request) {
        return service.requestRedo(reportId, request == null ? null : request.reviewNote());
    }

    @DeleteMapping("/reports/{reportId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteReport(@PathVariable Long reportId) {
        service.deleteReport(reportId);
    }

    public record AssignRequest(Long technicianId) {}
    public record ReviewRequest(String reviewNote) {}
    public record CreateTechnicianRequest(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Email @Size(max = 190) String email,
            @NotBlank @Size(min = 12, max = 100) String password,
            @Size(max = 40) String phone) {}
}
