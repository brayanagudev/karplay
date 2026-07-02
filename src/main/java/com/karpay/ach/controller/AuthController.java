package com.karpay.ach.controller;

import com.karpay.ach.domain.AppUser;
import com.karpay.ach.dto.request.LoginRequest;
import com.karpay.ach.dto.response.TokenResponse;
import com.karpay.ach.repository.AppUserRepository;
import com.karpay.ach.security.JwtService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Auth", description = "Demo login that issues a JWT for the ADMIN / FINTECH / AUDITOR roles seeded in the database")
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final AppUserRepository appUserRepository;

    public AuthController(AuthenticationManager authenticationManager, JwtService jwtService,
                           AppUserRepository appUserRepository) {
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.appUserRepository = appUserRepository;
    }

    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest request) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.username(), request.password()));

        AppUser user = appUserRepository.findByUsername(authentication.getName()).orElseThrow();
        var fintechId = user.getFintech() != null ? user.getFintech().getId() : null;

        String token = jwtService.generateToken(user.getUsername(), user.getRole().name(), fintechId);
        return new TokenResponse(token, "Bearer", jwtService.getExpirationSeconds());
    }
}
