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
                "Qwen is not active for this run, so I can't answer with AI right now. The case checks and human review are still available; restart with the Qwen launcher to try again.",
                null, null, null);
    }
}
