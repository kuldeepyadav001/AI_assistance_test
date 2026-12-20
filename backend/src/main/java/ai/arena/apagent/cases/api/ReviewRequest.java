package ai.arena.apagent.cases.api;

import ai.arena.apagent.cases.domain.ReviewAction;
import jakarta.validation.constraints.Size;

public record ReviewRequest(
        ReviewAction action,
        @Size(max = 500) String reason
) {
}
