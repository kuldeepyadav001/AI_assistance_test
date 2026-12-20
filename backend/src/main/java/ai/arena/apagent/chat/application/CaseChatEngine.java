package ai.arena.apagent.chat.application;

import ai.arena.apagent.cases.domain.InvoiceCase;

public interface CaseChatEngine {
    CaseChatResponse respond(InvoiceCase invoiceCase, String question);
}
