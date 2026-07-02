package com.karpay.ach.controller;

import com.karpay.ach.dto.request.AchValidateRequest;
import com.karpay.ach.dto.response.AchValidateResponse;
import com.karpay.ach.service.AchSimulatorService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Simulated external ACH network endpoint. Karpay has no real ACH sandbox for this exercise, so
 * this controller plays that role: it accepts a validation request, returns PROCESSING right away,
 * and asynchronously calls back our own webhook (see {@link AchSimulatorService}).
 */
@Tag(name = "ACH Simulator", description = "Stand-in for the external ACH network (not part of Karpay's own API surface)")
@RestController
@RequestMapping("/ach")
public class AchSimulatorController {

    private final AchSimulatorService simulatorService;

    public AchSimulatorController(AchSimulatorService simulatorService) {
        this.simulatorService = simulatorService;
    }

    @PostMapping("/validate")
    public ResponseEntity<AchValidateResponse> validate(@RequestBody AchValidateRequest request) {
        String reference = "ACH" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
        simulatorService.scheduleAsyncCallback(reference);
        return ResponseEntity.ok(new AchValidateResponse(reference, "PROCESSING"));
    }
}
