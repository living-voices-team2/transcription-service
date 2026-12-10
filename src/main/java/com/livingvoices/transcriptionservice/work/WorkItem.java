package com.livingvoices.transcriptionservice.work;

import java.time.OffsetDateTime;

public record WorkItem(
        Long id,
        Long recordingId,
        String transcriberId,
        String translatorId,
        String transcribedText,
        String translatedText,
        OffsetDateTime dateTranscribed,
        OffsetDateTime dateTranslated
) {
}
