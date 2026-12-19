package ai.arena.apagent.chat;

import ai.arena.apagent.cases.InvoiceCase;

public interface CaseChatEngine {
    CaseChatResponse respond(InvoiceCase invoiceCase, String question);
}
