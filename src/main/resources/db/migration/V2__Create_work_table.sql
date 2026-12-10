CREATE TABLE transcription_work (
    id BIGSERIAL PRIMARY KEY,
    recording_id BIGINT NOT NULL UNIQUE,

    transcriber_id VARCHAR(255),
    translator_id VARCHAR(255),

    transcribed_text TEXT,
    translated_text TEXT,

    date_transcribed TIMESTAMPTZ,
    date_translated TIMESTAMPTZ
);
