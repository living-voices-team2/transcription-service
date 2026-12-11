package com.livingvoices.transcriptionservice.event;

import java.util.UUID;

public record TranscriptionRequested(
        UUID eventId,
        Long recordingId
) {
}
