package com.livingvoices.transcriptionservice.event;

import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EventConsumers {

    private static final Logger log =
            LoggerFactory.getLogger(EventConsumers.class);

    @Bean
    public Consumer<TranscriptionRequested> transcriptionRequested(
            RecordingEventHandler handler) {

        return event -> {

            if (!handler.handle(event)) {

                log.info("Duplicate event {}: ignored",
                        event.eventId());

                return;
            }

            log.info(
                    "Transcription requested for recording {}. Work initialized. Event ID: {}",
                    event.recordingId(),
                    event.eventId());
        };
    }
}
