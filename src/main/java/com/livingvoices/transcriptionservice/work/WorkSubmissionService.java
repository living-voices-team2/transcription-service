package com.livingvoices.transcriptionservice.work;

import java.util.UUID;

import com.livingvoices.transcriptionservice.event.TranscriptionCompleted;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkSubmissionService {

    private final WorkRepository repository;
    private final ApplicationEventPublisher events;

    public WorkSubmissionService(
            WorkRepository repository,
            ApplicationEventPublisher events) {
        this.repository = repository;
        this.events = events;
    }

    @Transactional
    public boolean submitTranscription(
            WorkItem item,
            String username,
            String content) {

        boolean submitted = repository.submitTranscription(
                item.id(), username, content);

        if (submitted) {
            events.publishEvent(
                    new TranscriptionCompleted(
                            UUID.randomUUID(),
                            item.recordingId()));
        }

        return submitted;
    }

    @Transactional
    public boolean submitTranslation(
            WorkItem item,
            String username,
            String content) {

        return repository.submitTranslation(
                item.id(), username, content);
    }
}
