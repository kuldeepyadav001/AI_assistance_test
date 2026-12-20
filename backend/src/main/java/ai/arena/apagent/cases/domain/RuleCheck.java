package ai.arena.apagent.cases.domain;

import java.util.List;

public record RuleCheck(
        String code,
        CheckOutcome outcome,
        String message,
        List<String> evidenceRefs
) {
    public RuleCheck {
        evidenceRefs = evidenceRefs == null ? List.of() : List.copyOf(evidenceRefs);
    }
}
