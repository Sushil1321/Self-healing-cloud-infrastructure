package backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

class AuthServiceTest {

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        userRepository = org.mockito.Mockito.mock(UserRepository.class);
        passwordEncoder = new BCryptPasswordEncoder();
        JwtService jwtService = new JwtService(
            "local-test-secret-which-is-long-enough-for-hs256-12345",
            60000);
        authService = new AuthService(userRepository, passwordEncoder, jwtService);
    }

    @Test
    void registrationStoresBcryptHashAndReturnsSafeUserDetails() {
        when(userRepository.existsByEmail("demo@example.com")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AuthDtos.UserResponse response = authService.register(
            new AuthDtos.RegisterRequest("Demo User", " Demo@Example.com ", "ChangeMe123!"));

        var savedUser = org.mockito.ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(savedUser.capture());
        assertTrue(passwordEncoder.matches("ChangeMe123!", savedUser.getValue().getPassword()));
        assertFalse("ChangeMe123!".equals(savedUser.getValue().getPassword()));
        assertEquals("demo@example.com", response.email());
        assertEquals("Demo User", response.name());
    }

    @Test
    void registrationRejectsAnAlreadyUsedEmail() {
        when(userRepository.existsByEmail("demo@example.com")).thenReturn(true);

        ResponseStatusException exception = assertThrows(
            ResponseStatusException.class,
            () -> authService.register(
                new AuthDtos.RegisterRequest("Demo User", "demo@example.com", "ChangeMe123!")));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void loginReturnsJwtForMatchingPassword() {
        User user = new User("Demo User", "demo@example.com", passwordEncoder.encode("ChangeMe123!"));
        when(userRepository.findByEmail("demo@example.com")).thenReturn(Optional.of(user));

        AuthDtos.AuthResponse response = authService.login(
            new AuthDtos.LoginRequest("demo@example.com", "ChangeMe123!"));

        assertNotNull(response.token());
        assertFalse(response.token().isBlank());
        assertEquals("Bearer", response.tokenType());
    }

    @Test
    void loginRejectsIncorrectPassword() {
        User user = new User("Demo User", "demo@example.com", passwordEncoder.encode("CorrectPass123!"));
        when(userRepository.findByEmail("demo@example.com")).thenReturn(Optional.of(user));

        ResponseStatusException exception = assertThrows(
            ResponseStatusException.class,
            () -> authService.login(new AuthDtos.LoginRequest("demo@example.com", "WrongPass123!")));

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatusCode());
    }
}
