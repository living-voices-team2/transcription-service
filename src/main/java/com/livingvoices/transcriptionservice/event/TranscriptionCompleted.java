package com.livingvoices.transcriptionservice.event;

import java.util.UUID;

public record TranscriptionCompleted(
        UUID eventId,
        Long recordingId
) {
}
