package ai.arena.apagent.triage;

import ai.arena.apagent.cases.domain.CaseStatus;
import ai.arena.apagent.cases.domain.RuleCheck;

import java.util.List;

public record TriageResult(CaseStatus status, List<RuleCheck> checks) {
    public TriageResult {
        checks = checks == null ? List.of() : List.copyOf(checks);
    }
}
