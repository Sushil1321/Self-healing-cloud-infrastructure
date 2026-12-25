package backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private static final String SECRET = "local-test-secret-which-is-long-enough-for-hs256-12345";

    @Test
    void generatedTokenContainsTheUserEmail() {
        JwtService jwtService = new JwtService(SECRET, 60000);
        User user = new User("Demo User", "demo@example.com", "not-used-by-token");

        String token = jwtService.generateToken(user);

        assertEquals("demo@example.com", jwtService.extractSubject(token));
    }

    @Test
    void tokenWithChangedSignatureIsRejected() {
        JwtService jwtService = new JwtService(SECRET, 60000);
        User user = new User("Demo User", "demo@example.com", "not-used-by-token");
        String token = jwtService.generateToken(user);
        int signaturePosition = token.lastIndexOf('.') + 2;
        char signatureCharacter = token.charAt(signaturePosition);
        String tamperedToken = token.substring(0, signaturePosition)
            + (signatureCharacter == 'a' ? 'b' : 'a')
            + token.substring(signaturePosition + 1);

        assertThrows(RuntimeException.class, () -> jwtService.extractSubject(tamperedToken));
    }
}
