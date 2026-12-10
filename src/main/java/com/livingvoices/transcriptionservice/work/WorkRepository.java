package com.livingvoices.transcriptionservice.work;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class WorkRepository {

    private final JdbcClient jdbc;

    public WorkRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean createForRecording(Long recordingId) {
        return jdbc.sql("""
                INSERT INTO transcription_work (recording_id)
                VALUES (:recordingId)
                ON CONFLICT (recording_id) DO NOTHING
                """)
                .param("recordingId", recordingId)
                .update() == 1;
    }

    public Optional<WorkItem> findById(Long id) {
        return jdbc.sql("""
                SELECT *
                FROM transcription_work
                WHERE id = :id
                """)
                .param("id", id)
                .query(WorkItem.class)
                .optional();
    }

    public List<WorkItem> findAvailable() {
        return jdbc.sql("""
                SELECT *
                FROM transcription_work
                WHERE transcriber_id IS NULL
                   OR (translator_id IS NULL
                       AND date_transcribed IS NOT NULL)
                ORDER BY id
                """)
                .query(WorkItem.class)
                .list();
    }

    public boolean claimTranscription(Long id, String username) {
        return jdbc.sql("""
                UPDATE transcription_work
                SET transcriber_id = :username
                WHERE id = :id
                  AND transcriber_id IS NULL
                """)
                .param("id", id)
                .param("username", username)
                .update() == 1;
    }

    public boolean claimTranslation(Long id, String username) {
        return jdbc.sql("""
                UPDATE transcription_work
                SET translator_id = :username
                WHERE id = :id
                  AND translator_id IS NULL
                  AND date_transcribed IS NOT NULL
                """)
                .param("id", id)
                .param("username", username)
                .update() == 1;
    }


    public boolean submitTranscription(
            Long id, String username, String content) {

        return jdbc.sql("""
                UPDATE transcription_work
                SET transcribed_text = :content,
                    date_transcribed = now()
                WHERE id = :id
                  AND transcriber_id = :username
                  AND date_transcribed IS NULL
                """)
                .param("id", id)
                .param("username", username)
                .param("content", content)
                .update() == 1;
    }

    public boolean submitTranslation(
            Long id, String username, String content) {

        return jdbc.sql("""
                UPDATE transcription_work
                SET translated_text = :content,
                    date_translated = now()
                WHERE id = :id
                  AND translator_id = :username
                  AND date_transcribed IS NOT NULL
                  AND date_translated IS NULL
                """)
                .param("id", id)
                .param("username", username)
                .param("content", content)
                .update() == 1;
    }
}
