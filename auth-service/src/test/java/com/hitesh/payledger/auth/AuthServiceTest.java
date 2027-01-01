
package com.hitesh.payledger.auth;

import com.hitesh.payledger.auth.dto.LoginRequest;
import com.hitesh.payledger.auth.dto.LogoutRequest;
import com.hitesh.payledger.auth.dto.RefreshRequest;
import com.hitesh.payledger.auth.dto.RegisterRequest;
import com.hitesh.payledger.auth.security.JwtService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(
                userRepository,
                refreshTokenRepository,
                passwordEncoder,
                jwtService,
                604800000L
        );
    }

    @Test
    void registerCreatesNewUserAndRefreshToken() {
        RegisterRequest request =
                new RegisterRequest("test@example.com", "password123");

        when(userRepository.existsByEmailIgnoreCase("test@example.com"))
                .thenReturn(false);

        when(passwordEncoder.encode("password123"))
                .thenReturn("hashed-password");

        when(jwtService.generateAccessToken(any(User.class)))
                .thenReturn("access-token");

        var response = authService.register(request);

        assertEquals("access-token", response.accessToken());
        assertEquals("test@example.com", response.email());
        assertEquals("USER", response.role());

        verify(userRepository).save(any(User.class));
        verify(refreshTokenRepository).save(any(RefreshToken.class));
    }

    @Test
    void registerRejectsExistingEmail() {
        RegisterRequest request =
                new RegisterRequest("test@example.com", "password123");

        when(userRepository.existsByEmailIgnoreCase("test@example.com"))
                .thenReturn(true);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> authService.register(request)
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void loginSucceedsWithCorrectPassword() {
        User user = new User();
        user.setEmail("test@example.com");
        user.setPasswordHash("hashed-password");

        when(userRepository.findByEmailIgnoreCase("test@example.com"))
                .thenReturn(Optional.of(user));

        when(passwordEncoder.matches("password123", "hashed-password"))
                .thenReturn(true);

        when(jwtService.generateAccessToken(user))
                .thenReturn("access-token");

        var response = authService.login(
                new LoginRequest("test@example.com", "password123")
        );

        assertEquals("access-token", response.accessToken());
        assertEquals("test@example.com", response.email());

        verify(refreshTokenRepository).save(any(RefreshToken.class));
    }

    @Test
    void loginRejectsIncorrectPassword() {
        User user = new User();
        user.setEmail("test@example.com");
        user.setPasswordHash("hashed-password");

        when(userRepository.findByEmailIgnoreCase("test@example.com"))
                .thenReturn(Optional.of(user));

        when(passwordEncoder.matches("wrong-password", "hashed-password"))
                .thenReturn(false);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> authService.login(
                        new LoginRequest("test@example.com", "wrong-password")
                )
        );

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatusCode());

        verify(refreshTokenRepository, never()).save(any(RefreshToken.class));
    }

    @Test
    void refreshSucceedsWithValidToken() throws Exception {
        String rawToken = "valid-refresh-token";
        UUID userId = UUID.randomUUID();

        RefreshToken storedToken = new RefreshToken();
        storedToken.setUserId(userId);
        storedToken.setTokenHash(hashToken(rawToken));
        storedToken.setExpiresAt(Instant.now().plusSeconds(60));

        User user = new User();
        user.setEmail("test@example.com");

        when(refreshTokenRepository.findByTokenHash(hashToken(rawToken)))
                .thenReturn(Optional.of(storedToken));

        when(userRepository.findById(userId))
                .thenReturn(Optional.of(user));

        when(jwtService.generateAccessToken(user))
                .thenReturn("new-access-token");

        var response = authService.refresh(new RefreshRequest(rawToken));

        assertEquals("new-access-token", response.accessToken());
        assertEquals(rawToken, response.refreshToken());

        verify(userRepository).findById(userId);
    }

    @Test
    void refreshRejectsExpiredToken() throws Exception {
        String rawToken = "expired-refresh-token";

        RefreshToken storedToken = new RefreshToken();
        storedToken.setTokenHash(hashToken(rawToken));
        storedToken.setExpiresAt(Instant.now().minusSeconds(60));

        when(refreshTokenRepository.findByTokenHash(hashToken(rawToken)))
                .thenReturn(Optional.of(storedToken));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> authService.refresh(new RefreshRequest(rawToken))
        );

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatusCode());

        verify(userRepository, never()).findById(any());
    }

    @Test
    void refreshRejectsRevokedToken() throws Exception {
        String rawToken = "revoked-refresh-token";

        RefreshToken storedToken = new RefreshToken();
        storedToken.setTokenHash(hashToken(rawToken));
        storedToken.setExpiresAt(Instant.now().plusSeconds(60));
        storedToken.setRevokedAt(Instant.now());

        when(refreshTokenRepository.findByTokenHash(hashToken(rawToken)))
                .thenReturn(Optional.of(storedToken));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> authService.refresh(new RefreshRequest(rawToken))
        );

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatusCode());

        verify(userRepository, never()).findById(any());
    }

    private String hashToken(String token) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256")
                .digest(token.getBytes(StandardCharsets.UTF_8));

        return Base64.getEncoder().encodeToString(hash);
    }

    @Test
    void logoutRevokesExistingRefreshToken() throws Exception {
        String rawToken = "valid-refresh-token";

        RefreshToken storedToken = new RefreshToken();
        storedToken.setTokenHash(hashToken(rawToken));
        storedToken.setExpiresAt(Instant.now().plusSeconds(60));

        when(refreshTokenRepository.findByTokenHash(hashToken(rawToken)))
                .thenReturn(Optional.of(storedToken));

        authService.logout(new LogoutRequest(rawToken));

        assertNotNull(storedToken.getRevokedAt());

        verify(refreshTokenRepository).findByTokenHash(hashToken(rawToken));
    }


    @Test
    void loginRejectsUnknownEmail() {
        when(userRepository.findByEmailIgnoreCase("unknown@example.com"))
                .thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> authService.login(
                        new LoginRequest("unknown@example.com", "password123")
                )
        );

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatusCode());

        verify(passwordEncoder, never()).matches(any(), any());
        verify(refreshTokenRepository, never()).save(any(RefreshToken.class));
    }

    @Test
    void refreshRejectsUnknownToken() throws Exception {
        String rawToken = "unknown-refresh-token";

        when(refreshTokenRepository.findByTokenHash(hashToken(rawToken)))
                .thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> authService.refresh(new RefreshRequest(rawToken))
        );

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatusCode());

        verify(userRepository, never()).findById(any());
    }
}
