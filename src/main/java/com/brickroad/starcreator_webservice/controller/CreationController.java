package com.brickroad.starcreator_webservice.controller;

import com.brickroad.starcreator_webservice.config.RequiresApiKey;
import com.brickroad.starcreator_webservice.entity.ud.StarSystem;
import com.brickroad.starcreator_webservice.service.CreationService;
import com.brickroad.starcreator_webservice.service.SystemPersistenceService;
import com.brickroad.starcreator_webservice.utils.visualization.OrbitalAnalysisHtmlGenerator;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Generation", description = "Endpoints for generating random celestial bodies and star systems")
public class CreationController {

    private final CreationService creationService;
    private final SystemPersistenceService persistenceService;

    public CreationController(CreationService creationService,
                              SystemPersistenceService persistenceService) {
        this.creationService = creationService;
        this.persistenceService = persistenceService;
    }

    @Operation(
        summary = "Generate a random star system",
        description = "Generates a complete star system including stars, planets with moons and rings, asteroid belts, "
            + "and a system classification with scout report. Systems can be single, binary, or trinary star configurations."
    )
    @ApiResponse(responseCode = "200", description = "Star system generated successfully",
        content = @Content(mediaType = "application/json", schema = @Schema(implementation = StarSystem.class)))
    @GetMapping("/solarsystem")
    public ResponseEntity<StarSystem> createSolarSystem() {
        return ResponseEntity.ok(creationService.createStarSystem());
    }

    @Operation(
        summary = "Generate a star system with orbital analysis visualization",
        description = "Generates a random star system and returns an HTML page with an interactive orbital simulation."
    )
    @ApiResponse(responseCode = "200", description = "HTML orbital analysis generated",
        content = @Content(mediaType = "text/html"))
    @Hidden
    @GetMapping(value = "/solarsystem/orbital-analysis", produces = "text/html")
    public ResponseEntity<String> createSolarSystemWithOrbitalAnalysis() {

        StarSystem system = creationService.createStarSystem();
        String html = OrbitalAnalysisHtmlGenerator.generate(system);

        return ResponseEntity.ok(html);
    }

    // ── Persistence Endpoints ──

    @Operation(
        summary = "Generate and save a star system",
        description = "Generates a complete star system and persists it to the database. "
            + "Returns the saved system with its assigned database IDs."
    )
    @ApiResponse(responseCode = "200", description = "Star system generated and saved",
        content = @Content(mediaType = "application/json", schema = @Schema(implementation = StarSystem.class)))
    @ApiResponse(responseCode = "401", description = "Missing or invalid API key", content = @Content)
    @SecurityRequirement(name = "ApiKey")
    @RequiresApiKey
    @PostMapping("/solarsystem")
    public ResponseEntity<StarSystem> createAndSaveSystem() {
        StarSystem system = creationService.createStarSystem();
        StarSystem saved = persistenceService.saveSystem(system);
        return ResponseEntity.ok(saved);
    }

    @Operation(
        summary = "Load a star system from the database",
        description = "Retrieves a previously saved star system by its ID. "
            + "Includes all cascaded entities (stars, planets, moons, belts, asteroids) "
            + "and recomputes the system classification."
    )
    @ApiResponse(responseCode = "200", description = "Star system loaded successfully",
        content = @Content(mediaType = "application/json", schema = @Schema(implementation = StarSystem.class)))
    @ApiResponse(responseCode = "404", description = "Star system not found")
    @GetMapping("/solarsystem/{id}")
    public ResponseEntity<StarSystem> loadSystem(@PathVariable Long id) {
        return persistenceService.loadSystem(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }
}
