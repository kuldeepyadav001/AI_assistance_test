package ai.arena.apagent.security;

import java.time.Instant;
import java.util.List;

public record AuthResponse(
        String accessToken,
        String tokenType,
        Instant expiresAt,
        String username,
        List<String> roles
) {
    public AuthResponse {
        roles = roles == null ? List.of() : List.copyOf(roles);
    }
}
