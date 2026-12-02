package com.livingvoices.transcriptionservice.event;

import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ProcessedEvents {

    private final JdbcClient jdbc;

    public ProcessedEvents(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean firstTime(UUID eventId) {
        return jdbc.sql("""
                INSERT INTO processed_event (event_id)
                VALUES (:id)
                ON CONFLICT DO NOTHING
                """)
                .param("id", eventId)
                .update() == 1;
    }
}
