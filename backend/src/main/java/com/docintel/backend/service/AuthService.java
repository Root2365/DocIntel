package com.docintel.backend.service;

import com.docintel.backend.common.exception.BadRequestException;
import com.docintel.backend.common.exception.ConflictException;
import com.docintel.backend.config.JwtService;
import com.docintel.backend.entity.Role;
import com.docintel.backend.entity.User;
import com.docintel.backend.repository.UserRepository;
import com.docintel.backend.dto.AuthRequest;
import org.springframework.beans.factory.annotation.Value;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Locale;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    @Value("${admin.bootstrap.email:${ADMIN_BOOTSTRAP_EMAIL:}}")
    private String adminBootstrapEmail;

    /**
     * Register a new user
     */
    public String register(AuthRequest request) {
        if (request.getName() == null || request.getName().isBlank()) {
            throw new BadRequestException("Name is required.");
        }

        String email = normalizeEmail(request.getEmail());
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("Email is already registered.");
        }

        User user = User.builder()
                .name(request.getName())
                .email(email)
                .password(
                        passwordEncoder.encode(
                                request.getPassword()
                        )
                )
                .role(isBootstrapAdminEmail(email) ? Role.ADMIN : Role.USER)
                .build();

        try {
            userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("Email is already registered.", ex);
        }

        return jwtService.generateToken(user);
    }

    /**
     * Login existing user
     */
    public String login(AuthRequest request) {

        String email = normalizeEmail(request.getEmail());
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() ->
                        new BadRequestException(
                                "Invalid email or password."
                        ));

        boolean passwordMatches =
                passwordEncoder.matches(
                        request.getPassword(),
                        user.getPassword()
                );

        if (!passwordMatches) {
            throw new BadRequestException(
                    "Invalid email or password."
            );
        }

        boolean accountUpdated = false;
        if (!email.equals(user.getEmail())) {
            user.setEmail(email);
            accountUpdated = true;
        }
        if (isBootstrapAdminEmail(email) && user.getRole() != Role.ADMIN) {
            user.setRole(Role.ADMIN);
            accountUpdated = true;
        }
        if (accountUpdated) {
            userRepository.save(user);
        }

        return jwtService.generateToken(user);
    }

    private boolean isBootstrapAdminEmail(String email) {
        return adminBootstrapEmail != null
                && !adminBootstrapEmail.isBlank()
                && email != null
                && adminBootstrapEmail.trim().equalsIgnoreCase(email.trim());
    }

    private String normalizeEmail(String email) {
        if (email == null || email.isBlank()) {
            throw new BadRequestException("Email is required.");
        }
        return email.trim().toLowerCase(Locale.ROOT);
    }

}
