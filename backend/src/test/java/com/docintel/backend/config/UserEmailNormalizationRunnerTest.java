package com.docintel.backend.config;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationArguments;
import org.springframework.jdbc.core.JdbcTemplate;

class UserEmailNormalizationRunnerTest {

    @Test
    void normalizesExistingEmailsAndCreatesCaseInsensitiveUniqueIndex() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        doReturn(0).when(jdbcTemplate).queryForObject(anyString(), eq(Integer.class));
        UserEmailNormalizationRunner runner = new UserEmailNormalizationRunner(jdbcTemplate);

        runner.run(mock(ApplicationArguments.class));

        verify(jdbcTemplate).update(
                "UPDATE users SET email = lower(trim(email)) WHERE email <> lower(trim(email))"
        );
        verify(jdbcTemplate).execute(
                "CREATE UNIQUE INDEX IF NOT EXISTS users_email_normalized_uidx "
                        + "ON users (lower(trim(email)))"
        );
    }

    @Test
    void stopsStartupWhenExistingCaseInsensitiveDuplicatesAreFound() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        doReturn(1).when(jdbcTemplate).queryForObject(anyString(), eq(Integer.class));
        UserEmailNormalizationRunner runner = new UserEmailNormalizationRunner(jdbcTemplate);

        assertThrows(
                IllegalStateException.class,
                () -> runner.run(mock(ApplicationArguments.class))
        );

        verify(jdbcTemplate, never()).update(anyString());
        verify(jdbcTemplate, never()).execute(anyString());
    }
}
