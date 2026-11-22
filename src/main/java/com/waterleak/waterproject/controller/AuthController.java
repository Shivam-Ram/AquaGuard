package com.waterleak.waterproject.controller;

import com.waterleak.waterproject.model.UserAccount;
import com.waterleak.waterproject.model.UserRole;
import com.waterleak.waterproject.repository.UserAccountRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final UserAccountRepository users;
    private final PasswordEncoder passwordEncoder;

    public AuthController(UserAccountRepository users, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public RegisterResponse register(@Valid @RequestBody RegisterRequest request) {
        String email = request.email().trim().toLowerCase();
        if (users.existsByEmailIgnoreCase(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with this email already exists.");
        }
        UserAccount account = users.save(new UserAccount(
                request.name().trim(), email, passwordEncoder.encode(request.password()),
                UserRole.REPORTER, request.phone() == null ? null : request.phone().trim()));
        return new RegisterResponse(account.getId(), account.getName(), account.getEmail());
    }

    public record RegisterRequest(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Email @Size(max = 190) String email,
            @NotBlank @Size(min = 12, max = 100) String password,
            @Size(max = 40) String phone) {}

    public record RegisterResponse(Long id, String name, String email) {}
}
