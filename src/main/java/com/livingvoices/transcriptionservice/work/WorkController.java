package com.livingvoices.transcriptionservice.work;

import java.util.ArrayList;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/work")
public class WorkController {

    private final WorkRepository repository;
    private final RecordingAccessClient accessClient;

    public WorkController(
            WorkRepository repository,
            RecordingAccessClient accessClient) {
        this.repository = repository;
        this.accessClient = accessClient;
    }

    public enum WorkType {
        TRANSCRIPTION,
        TRANSLATION
    }

    public record ClaimRequest(
            @NotNull WorkType type
    ) {}

    public record WorkSummary(
            Long id,
            Long recordingId,
            List<WorkType> availableTypes
    ) {}

    public record ClaimResponse(
            Long id,
            Long recordingId,
            WorkType type,
            String claimedBy
    ) {}

    @GetMapping
    public List<WorkSummary> available(
            @AuthenticationPrincipal Jwt jwt) {

        boolean transcriber = hasRole(jwt, "transcriber");
        boolean translator = hasRole(jwt, "translator");

        if (!transcriber && !translator) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Transcriber or translator role required");
        }

        List<WorkSummary> result = new ArrayList<>();

        for (WorkItem item : repository.findAvailable()) {

            List<WorkType> types = new ArrayList<>();

            if (transcriber && item.transcriberId() == null) {
                types.add(WorkType.TRANSCRIPTION);
            }

            if (translator
                    && item.translatorId() == null
                    && item.dateTranscribed() != null) {

                types.add(WorkType.TRANSLATION);
            }

            if (!types.isEmpty()
                    && accessClient.canAccess(
                            item.recordingId(), jwt)) {

                result.add(new WorkSummary(
                        item.id(),
                        item.recordingId(),
                        types));
            }
        }

        return result;
    }

    @PostMapping("/{id}/claim")
    public ClaimResponse claim(
            @PathVariable Long id,
            @Valid @RequestBody ClaimRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        String requiredRole =
                request.type() == WorkType.TRANSCRIPTION
                        ? "transcriber"
                        : "translator";

        if (!hasRole(jwt, requiredRole)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Required role: " + requiredRole);
        }

        String username =
                jwt.getClaimAsString("preferred_username");

        if (username == null || username.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Authenticated username required");
        }

        WorkItem item = repository.findById(id)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Work item not found"));

        if (!accessClient.canAccess(item.recordingId(), jwt)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Recording access denied");
        }

        boolean claimed = switch (request.type()) {
            case TRANSCRIPTION ->
                    repository.claimTranscription(id, username);

            case TRANSLATION ->
                    repository.claimTranslation(id, username);
        };

        if (!claimed) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Work is already claimed or not available");
        }

        return new ClaimResponse(
                item.id(),
                item.recordingId(),
                request.type(),
                username);
    }

    private boolean hasRole(Jwt jwt, String role) {
        List<String> roles =
                jwt.getClaimAsStringList("roles");

        return roles != null && roles.contains(role);
    }
}
