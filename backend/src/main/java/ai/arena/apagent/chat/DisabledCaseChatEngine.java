package ai.arena.apagent.chat;

import ai.arena.apagent.cases.InvoiceCase;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(name = "ap-agent.ai.enabled", havingValue = "false", matchIfMissing = true)
public class DisabledCaseChatEngine implements CaseChatEngine {
    @Override
    public CaseChatResponse respond(InvoiceCase invoiceCase, String question) {
        return new CaseChatResponse(CaseChatStatus.DISABLED,
                "Case-scoped AI chat is disabled in this environment. The local model must be explicitly enabled; deterministic checks and human review remain available.",
                null, null, null);
    }
}
