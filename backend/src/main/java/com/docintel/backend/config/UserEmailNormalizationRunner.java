package com.docintel.backend.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
@Slf4j
public class UserEmailNormalizationRunner implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Integer duplicateGroups = jdbcTemplate.queryForObject(
                """
                        SELECT COUNT(*)
                        FROM (
                            SELECT lower(trim(email))
                            FROM users
                            GROUP BY lower(trim(email))
                            HAVING COUNT(*) > 1
                        ) duplicate_emails
                        """,
                Integer.class
        );
        if (duplicateGroups != null && duplicateGroups > 0) {
            log.error(
                    "Found {} case-insensitive duplicate email group(s). Resolve duplicates before startup.",
                    duplicateGroups
            );
            throw new IllegalStateException(
                    "Case-insensitive duplicate user emails must be resolved before startup."
            );
        }

        int normalizedCount = jdbcTemplate.update(
                "UPDATE users SET email = lower(trim(email)) "
                        + "WHERE email <> lower(trim(email))"
        );
        jdbcTemplate.execute(
                "CREATE UNIQUE INDEX IF NOT EXISTS users_email_normalized_uidx "
                        + "ON users (lower(trim(email)))"
        );
        if (normalizedCount > 0) {
            log.info("Normalized {} user email address(es)", normalizedCount);
        }
    }
}
