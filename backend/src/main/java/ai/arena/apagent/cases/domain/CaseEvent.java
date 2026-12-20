package ai.arena.apagent.cases.domain;

import java.time.Instant;

public record CaseEvent(
        Instant at,
        String actor,
        String action,
        String reason
) {
}
