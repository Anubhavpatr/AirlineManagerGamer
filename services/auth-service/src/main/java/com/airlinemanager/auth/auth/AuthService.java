package com.airlinemanager.auth.auth;

import com.airlinemanager.auth.auth.dto.AuthResponse;
import com.airlinemanager.auth.auth.dto.LoginRequest;
import com.airlinemanager.auth.auth.dto.RegisterRequest;
import com.airlinemanager.auth.jwt.JwtService;
import com.airlinemanager.auth.user.AppUser;
import com.airlinemanager.auth.user.AppUserRepository;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Service
public class AuthService {

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(AppUserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    public AuthResponse register(RegisterRequest request) {
        if (userRepository.existsByUsername(request.username())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Username already taken");
        }
        if (userRepository.existsByEmail(request.email())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered");
        }

        AppUser user = new AppUser(request.username(), request.email(), passwordEncoder.encode(request.password()));
        userRepository.save(user);

        return new AuthResponse(user.getUsername(), jwtService.generateToken(user.getUsername()));
    }

    public AuthResponse login(LoginRequest request) {
        AppUser user = userRepository.findByUsername(request.username())
                .orElseThrow(() -> new BadCredentialsException("Invalid username or password"));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new BadCredentialsException("Invalid username or password");
        }

        return new AuthResponse(user.getUsername(), jwtService.generateToken(user.getUsername()));
    }
}
