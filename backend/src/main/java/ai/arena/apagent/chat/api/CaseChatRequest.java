package ai.arena.apagent.chat.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CaseChatRequest(
        @NotBlank @Size(max = 500) String question
) {
}
