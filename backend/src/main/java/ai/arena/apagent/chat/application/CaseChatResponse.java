package ai.arena.apagent.chat.application;

import ai.arena.apagent.chat.retrieval.PolicyCitation;
import java.util.List;

public record CaseChatResponse(
        CaseChatStatus status,
        String answer,
        List<String> caseEvidenceRefs,
        List<PolicyCitation> policySources,
        List<String> uncertainties
) {
    public CaseChatResponse {
        caseEvidenceRefs = caseEvidenceRefs == null ? List.of() : List.copyOf(caseEvidenceRefs);
        policySources = policySources == null ? List.of() : List.copyOf(policySources);
        uncertainties = uncertainties == null ? List.of() : List.copyOf(uncertainties);
    }
}
