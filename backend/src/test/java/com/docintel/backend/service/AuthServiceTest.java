package com.docintel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.docintel.backend.common.exception.ConflictException;
import com.docintel.backend.config.JwtService;
import com.docintel.backend.dto.AuthRequest;
import com.docintel.backend.entity.Role;
import com.docintel.backend.entity.User;
import com.docintel.backend.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

class AuthServiceTest {

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private JwtService jwtService;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        jwtService = mock(JwtService.class);
        authService = new AuthService(userRepository, passwordEncoder, jwtService);
        ReflectionTestUtils.setField(authService, "adminBootstrapEmail", "test@gmail.com");
        when(jwtService.generateToken(any(User.class))).thenReturn("token");
    }

    @Test
    void registersTrimmedLowercaseBootstrapEmailAsAdministrator() {
        AuthRequest request = request(" TEST@gmail.com ");
        when(userRepository.existsByEmailIgnoreCase("test@gmail.com")).thenReturn(false);
        when(passwordEncoder.encode(request.getPassword())).thenReturn("encoded");

        assertEquals("token", authService.register(request));

        verify(userRepository).existsByEmailIgnoreCase("test@gmail.com");
        var userCaptor = org.mockito.ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(userCaptor.capture());
        assertEquals("test@gmail.com", userCaptor.getValue().getEmail());
        assertEquals(Role.ADMIN, userCaptor.getValue().getRole());
        verify(jwtService).generateToken(userCaptor.getValue());
    }

    @Test
    void rejectsAnotherRegistrationUsingDifferentEmailCase() {
        when(userRepository.existsByEmailIgnoreCase("test@gmail.com")).thenReturn(true);

        assertThrows(ConflictException.class, () -> authService.register(request(" Test@GMAIL.com ")));

        verify(userRepository).existsByEmailIgnoreCase("test@gmail.com");
    }

    @Test
    void mapsConcurrentDuplicateInsertToConflict() {
        when(userRepository.existsByEmailIgnoreCase("new@example.com")).thenReturn(false);
        when(passwordEncoder.encode("password")).thenReturn("encoded");
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        assertThrows(
                ConflictException.class,
                () -> authService.register(request(" New@Example.com "))
        );
    }

    @Test
    void logsInUsingTrimmedLowercaseEmailLookup() {
        AuthRequest request = request(" TEST@GMAIL.COM ");
        User user = User.builder()
                .id(1L)
                .name("Test Admin")
                .email(" TEST@gmail.com ")
                .password("encoded")
                .role(Role.USER)
                .build();
        when(userRepository.findByEmailIgnoreCase("test@gmail.com"))
                .thenReturn(Optional.of(user));
        when(passwordEncoder.matches(request.getPassword(), user.getPassword())).thenReturn(true);
        when(userRepository.save(user)).thenReturn(user);

        assertEquals("token", authService.login(request));

        verify(userRepository).findByEmailIgnoreCase("test@gmail.com");
        assertEquals("test@gmail.com", user.getEmail());
        assertEquals(Role.ADMIN, user.getRole());
        verify(userRepository).save(user);
        verify(jwtService).generateToken(user);
    }

    private AuthRequest request(String email) {
        AuthRequest request = new AuthRequest();
        request.setName("Test User");
        request.setEmail(email);
        request.setPassword("password");
        return request;
    }
}
