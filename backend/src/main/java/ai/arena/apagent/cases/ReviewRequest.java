package ai.arena.apagent.cases;

import jakarta.validation.constraints.Size;

public record ReviewRequest(
        ReviewAction action,
        @Size(max = 500) String reason
) {
}
