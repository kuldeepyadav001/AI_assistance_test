package ai.arena.apagent.agent.domain;

import ai.arena.apagent.cases.domain.CaseStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ExplanationDraft(
        @NotNull CaseStatus caseStatus,
        @NotBlank @Size(max = 800) String summary,
        @NotEmpty @Size(max = 8) List<@NotBlank @Size(max = 80) String> evidenceRefs,
        @Size(max = 5) List<@NotBlank @Size(max = 240) String> uncertainties,
        @NotNull AgentNextStep nextStep
) {
    public ExplanationDraft {
        evidenceRefs = evidenceRefs == null ? List.of() : List.copyOf(evidenceRefs);
        uncertainties = uncertainties == null ? List.of() : List.copyOf(uncertainties);
    }
}
