package com.waterleak.waterproject.controller;

import com.waterleak.waterproject.dto.DashboardView;
import com.waterleak.waterproject.dto.ReportView;
import com.waterleak.waterproject.dto.TechnicianView;
import com.waterleak.waterproject.service.AquaguardService;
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

    @PostMapping("/reports/{reportId}/assign")
    public ReportView assign(@PathVariable Long reportId, @RequestBody AssignRequest request) {
        return service.assign(reportId, request.technicianId());
    }

    public record AssignRequest(Long technicianId) {}
}
