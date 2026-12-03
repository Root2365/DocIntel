package com.docintel.backend.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class PdfDataMigration implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(ApplicationArguments args) {
        Boolean legacyColumnExists = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                    FROM information_schema.columns
                    WHERE table_schema = current_schema()
                      AND table_name = 'documents'
                      AND column_name = 'file_data'
                )
                """, Boolean.class);

        if (!Boolean.TRUE.equals(legacyColumnExists)) {
            return;
        }

        int migratedRows = jdbcTemplate.update("""
                INSERT INTO document_data (document_id, data)
                SELECT id, file_data
                FROM documents
                WHERE file_data IS NOT NULL
                ON CONFLICT (document_id) DO NOTHING
                """);

        if (migratedRows > 0) {
            log.info("Migrated {} legacy PDF binary records", migratedRows);
        }
    }
}
