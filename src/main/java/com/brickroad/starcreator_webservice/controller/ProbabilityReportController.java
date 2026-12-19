package com.brickroad.starcreator_webservice.controller;

import com.brickroad.starcreator_webservice.config.RequiresApiKey;
import com.brickroad.starcreator_webservice.request.ProbabilityReportRequest;
import com.brickroad.starcreator_webservice.response.ProbabilityReportResponse;
import com.brickroad.starcreator_webservice.service.ProbabilityReportService;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Hidden
@RestController
@RequestMapping("/api/v1")
public class ProbabilityReportController {

    private final ProbabilityReportService probabilityReportService;

    private static final int MAX_SYSTEM_COUNT = 10_000;

    @Autowired
    public ProbabilityReportController(ProbabilityReportService probabilityReportService) {
        this.probabilityReportService = probabilityReportService;
    }

    @Operation(summary = "Run System Probability Test",
            description = "Generates probability reports for N star systems. Returns immediately, reports are generated asynchronously.",
            tags = {"Probability Report"})
    @ApiResponse(responseCode = "200", description = "Report generation started")
    @ApiResponse(responseCode = "401", description = "Unauthorized - invalid or missing API key")
    @RequiresApiKey
    @PostMapping("/system-probability-test")
    public ResponseEntity<ProbabilityReportResponse> runProbabilityTest(
            @RequestBody ProbabilityReportRequest request) {

        int systemCount = request.getSystemCount();
        if (systemCount <= 0 || systemCount > MAX_SYSTEM_COUNT) {
            return ResponseEntity.badRequest()
                    .body(new ProbabilityReportResponse("error", 0, "system_count must be between 1 and " + MAX_SYSTEM_COUNT));
        }

        try {
            probabilityReportService.generateReportAsync(systemCount);
        } catch (TaskRejectedException e) {
            return ResponseEntity.status(503)
                    .body(new ProbabilityReportResponse("error", 0, "Too many reports queued, try again later"));
        }

        return ResponseEntity.ok(new ProbabilityReportResponse(
                "started", systemCount,
                "Probability report generation started for " + systemCount + " systems"));
    }
}
