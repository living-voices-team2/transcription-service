package com.livingvoices.transcriptionservice.event;

import com.livingvoices.transcriptionservice.work.WorkRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecordingEventHandler {

    private final ProcessedEvents processed;
    private final WorkRepository workRepository;

    public RecordingEventHandler(
            ProcessedEvents processed,
            WorkRepository workRepository) {
        this.processed = processed;
        this.workRepository = workRepository;
    }

    @Transactional
    public boolean handle(TranscriptionRequested event) {

        if (!processed.firstTime(event.eventId())) {
            return false;
        }

        workRepository.createForRecording(
                event.recordingId());

        return true;
    }
}
