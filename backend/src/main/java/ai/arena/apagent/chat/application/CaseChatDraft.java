package ai.arena.apagent.chat.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record CaseChatDraft(
        @NotBlank @Size(max = 3000) String answer,
        @Size(max = 10) List<@NotBlank @Size(max = 120) String> citations,
        @Size(max = 8) List<@NotBlank @Size(max = 500) String> uncertainties,
        boolean abstained
) {
    public CaseChatDraft {
        citations = citations == null ? List.of() : List.copyOf(citations);
        uncertainties = uncertainties == null ? List.of() : List.copyOf(uncertainties);
    }
}
