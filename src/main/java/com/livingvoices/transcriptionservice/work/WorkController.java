package com.livingvoices.transcriptionservice.work;

import java.util.ArrayList;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;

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
    private final WorkSubmissionService submissionService;

    public WorkController(
            WorkRepository repository,
            RecordingAccessClient accessClient,
            WorkSubmissionService submissionService) {
        this.repository = repository;
        this.accessClient = accessClient;
        this.submissionService = submissionService;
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


    public record SubmissionRequest(
            @NotBlank String content
    ) {}

    @GetMapping("/{id}")
    public WorkItem getWork(
            @PathVariable Long id,
            @AuthenticationPrincipal Jwt jwt) {

        if (!hasRole(jwt, "transcriber")
                && !hasRole(jwt, "translator")) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Transcriber or translator role required");
        }

        return authorizedWork(id, jwt);
    }

    @PutMapping("/{id}/transcription")
    public WorkItem submitTranscription(
            @PathVariable Long id,
            @Valid @RequestBody SubmissionRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        String username = requireUser(jwt, "transcriber");
        WorkItem item = authorizedWork(id, jwt);

        if (!username.equals(item.transcriberId())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Only the assigned transcriber may submit");
        }

        if (!submissionService.submitTranscription(
                item, username, request.content())) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Transcription is already completed");
        }

        return repository.findById(id).orElseThrow();
    }

    @PutMapping("/{id}/translation")
    public WorkItem submitTranslation(
            @PathVariable Long id,
            @Valid @RequestBody SubmissionRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        String username = requireUser(jwt, "translator");
        WorkItem item = authorizedWork(id, jwt);

        if (!username.equals(item.translatorId())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Only the assigned translator may submit");
        }

        if (!submissionService.submitTranslation(
                item, username, request.content())) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Translation is completed or not available");
        }

        return repository.findById(id).orElseThrow();
    }

    private WorkItem authorizedWork(Long id, Jwt jwt) {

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

        return item;
    }

    private String requireUser(Jwt jwt, String role) {

        if (!hasRole(jwt, role)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Required role: " + role);
        }

        String username =
                jwt.getClaimAsString("preferred_username");

        if (username == null || username.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Authenticated username required");
        }

        return username;
    }

    private boolean hasRole(Jwt jwt, String role) {
        List<String> roles =
                jwt.getClaimAsStringList("roles");

        return roles != null && roles.contains(role);
    }
}
