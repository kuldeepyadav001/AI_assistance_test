package ai.arena.apagent.web;

import java.time.Instant;
import java.util.List;

public record ApiError(
        Instant timestamp,
        int status,
        String code,
        String message,
        String requestId,
        List<String> details
) {
    public ApiError {
        details = details == null ? List.of() : List.copyOf(details);
    }
}
