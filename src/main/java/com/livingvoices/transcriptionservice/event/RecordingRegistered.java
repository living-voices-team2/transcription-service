package com.livingvoices.transcriptionservice.event;

import java.util.UUID;

public record RecordingRegistered(
        UUID eventId,
        Long recordingId
) {
}
