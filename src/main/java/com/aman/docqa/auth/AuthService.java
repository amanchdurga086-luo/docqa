package com.aman.docqa.auth;

import com.aman.docqa.user.User;
import com.aman.docqa.user.UserRepository;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public User register(String email, String rawPassword) {
        var normalizedEmail = User.normalizeEmail(email);
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new EmailAlreadyExistsException(normalizedEmail);
        }

        var passwordHash = passwordEncoder.encode(rawPassword);
        var user = new User(normalizedEmail, passwordHash);

        try {
            return userRepository.saveAndFlush(user);
        }
        catch (DataIntegrityViolationException exception) {
            throw new EmailAlreadyExistsException(normalizedEmail, exception);
        }
    }
}
