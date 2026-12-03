package com.docintel.backend.config;

import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class JwtServiceTest {

    @Test
    void rejectsMissingJwtSecret() {
        JwtService jwtService = new JwtService();
        ReflectionTestUtils.setField(jwtService, "secret", null);

        assertThrows(IllegalStateException.class, jwtService::init);
    }

    @Test
    void rejectsBlankOrShortJwtSecret() {
        JwtService jwtService = new JwtService();
        ReflectionTestUtils.setField(jwtService, "secret", " ");
        assertThrows(IllegalStateException.class, jwtService::init);

        ReflectionTestUtils.setField(jwtService, "secret", "too-short");
        assertThrows(IllegalStateException.class, jwtService::init);
    }
}
