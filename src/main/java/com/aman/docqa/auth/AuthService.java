package com.aman.docqa.auth;

import com.aman.docqa.user.User;
import com.aman.docqa.user.UserRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final Logger LOGGER = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public User register(String email, String rawPassword) {
        var normalizedEmail = User.normalizeEmail(email);
        if (userRepository.existsByEmail(normalizedEmail)) {
            LOGGER.warn("event=registration_rejected reason=email_already_exists");
            throw new EmailAlreadyExistsException(normalizedEmail);
        }

        var passwordHash = passwordEncoder.encode(rawPassword);
        var user = new User(normalizedEmail, passwordHash);

        try {
            var savedUser = userRepository.saveAndFlush(user);
            LOGGER.info("event=registration_succeeded userId={}", savedUser.getId());
            return savedUser;
        }
        catch (DataIntegrityViolationException exception) {
            LOGGER.warn("event=registration_rejected reason=email_already_exists");
            throw new EmailAlreadyExistsException(normalizedEmail, exception);
        }
    }

    @Transactional(readOnly = true)
    public String login(String email, String rawPassword) {
        var normalizedEmail = User.normalizeEmail(email);
        var user = userRepository.findByEmail(normalizedEmail)
                .filter(foundUser -> passwordEncoder.matches(rawPassword, foundUser.getPasswordHash()))
                .orElse(null);
        if (user == null) {
            LOGGER.warn("event=login_rejected reason=invalid_credentials");
            throw new InvalidCredentialsException();
        }

        LOGGER.info("event=login_succeeded userId={}", user.getId());
        return jwtService.issueToken(user.getId());
    }
}
