package com.livingvoices.transcriptionservice.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.cloud.stream.function.StreamBridge;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class TranscriptionEventPublisher {

    private static final Logger log =
            LoggerFactory.getLogger(
                    TranscriptionEventPublisher.class);

    private final StreamBridge streamBridge;

    public TranscriptionEventPublisher(
            StreamBridge streamBridge) {
        this.streamBridge = streamBridge;
    }

    @TransactionalEventListener(
            phase = TransactionPhase.AFTER_COMMIT)
    public void publish(TranscriptionCompleted event) {

        try {
            boolean sent = streamBridge.send(
                    "transcriptionCompleted-out-0", event);

            if (sent) {
                log.info(
                        "TranscriptionCompleted handed to binder for recording {}. Event ID: {}",
                        event.recordingId(),
                        event.eventId());
            } else {
                log.error(
                        "Failed to publish event {}",
                        event.eventId());
            }
        } catch (RuntimeException ex) {
            log.error(
                    "Failed to publish event {}",
                    event.eventId(), ex);
        }
    }
}
