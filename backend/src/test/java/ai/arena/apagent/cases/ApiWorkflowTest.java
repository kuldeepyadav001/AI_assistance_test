package ai.arena.apagent.cases;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiWorkflowTest {
    private static final Pattern TOKEN_PATTERN = Pattern.compile("\\\"accessToken\\\":\\\"([^\\\"]+)\\\"");
    private static final Pattern ID_PATTERN = Pattern.compile("\\\"id\\\":\\\"([^\\\"]+)\\\"");

    @Autowired
    private MockMvc mvc;

    @Test
    void requesterCanSubmitButCannotReviewAndReviewerCanApproveForNextStep() throws Exception {
        String requesterToken = login("requester", "test-requester-only");
        String invoiceJson = """
                {
                  "invoiceNumber":"API-100",
                  "vendorId":"V-100",
                  "purchaseOrderNumber":"PO-1001",
                  "invoiceDate":"2026-12-01",
                  "currencyCode":"INR",
                  "lines":[{"poLineId":"LINE-1","description":"Paper","quantity":10,"unitPrice":100.00,"lineAmount":1000.00}],
                  "subtotal":1000.00,
                  "taxAmount":180.00,
                  "totalAmount":1180.00
                }
                """;

        MvcResult created = mvc.perform(post("/api/cases")
                        .header("Authorization", "Bearer " + requesterToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invoiceJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("READY_FOR_REVIEW"))
                .andReturn();
        String caseId = capture(ID_PATTERN, created.getResponse().getContentAsString());

        mvc.perform(post("/api/cases/{id}/review", caseId)
                        .header("Authorization", "Bearer " + requesterToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"APPROVE_FOR_NEXT_STEP\"}"))
                .andExpect(status().isForbidden());

        String reviewerToken = login("reviewer", "test-reviewer-only");
        mvc.perform(post("/api/cases/{id}/review", caseId)
                        .header("Authorization", "Bearer " + reviewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"APPROVE_FOR_NEXT_STEP\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED_FOR_NEXT_STEP"))
                .andExpect(jsonPath("$.events.length()").value(2));
    }

    @Test
    void protectedEndpointsRequireAuthenticationAndBadPasswordIsRejected() throws Exception {
        mvc.perform(get("/api/cases")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"requester\",\"password\":\"incorrect\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void optionalExplanationEndpointRecordsDisabledRunWithoutChangingCaseStatus() throws Exception {
        String requesterToken = login("requester", "test-requester-only");
        mvc.perform(get("/api/agent/status").header("Authorization", "Bearer " + requesterToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.maxToolCalls").value(4));

        String invoiceJson = """
                {
                  "invoiceNumber":"API-AI-200",
                  "vendorId":"V-100",
                  "purchaseOrderNumber":"PO-1001",
                  "invoiceDate":"2026-12-01",
                  "currencyCode":"INR",
                  "lines":[{"poLineId":"LINE-1","description":"Paper","quantity":10,"unitPrice":100.00,"lineAmount":1000.00}],
                  "subtotal":1000.00,
                  "taxAmount":180.00,
                  "totalAmount":1180.00
                }
                """;
        MvcResult created = mvc.perform(post("/api/cases")
                        .header("Authorization", "Bearer " + requesterToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invoiceJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("READY_FOR_REVIEW"))
                .andReturn();
        String caseId = capture(ID_PATTERN, created.getResponse().getContentAsString());

        mvc.perform(post("/api/cases/{id}/explanation", caseId)
                        .header("Authorization", "Bearer " + requesterToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY_FOR_REVIEW"))
                .andExpect(jsonPath("$.agentRuns.length()").value(1))
                .andExpect(jsonPath("$.agentRuns[0].status").value("DISABLED"))
                .andExpect(jsonPath("$.agentRuns[0].nextStep").value("HUMAN_REVIEW"))
                .andExpect(jsonPath("$.events.length()").value(2));
    }

    @Test
    void missingInvoiceNumberIsAcceptedAsAnInformationException() throws Exception {
        String requesterToken = login("requester", "test-requester-only");
        String invoiceJson = """
                {
                  "vendorId":"V-100",
                  "purchaseOrderNumber":"PO-1001",
                  "invoiceDate":"2026-12-01",
                  "currencyCode":"INR",
                  "lines":[{"poLineId":"LINE-1","description":"Paper","quantity":10,"unitPrice":100.00,"lineAmount":1000.00}],
                  "subtotal":1000.00,
                  "taxAmount":180.00,
                  "totalAmount":1180.00
                }
                """;
        mvc.perform(post("/api/cases")
                        .header("Authorization", "Bearer " + requesterToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invoiceJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("NEEDS_INFORMATION"))
                .andExpect(jsonPath("$.checks[0].outcome").value("NEEDS_INFORMATION"));
    }

    @Test
    void returnWithoutReasonIsRejectedAndCaseRemainsOpen() throws Exception {
        String requesterToken = login("requester", "test-requester-only");
        String invoiceJson = """
                {
                  "invoiceNumber":"API-101",
                  "vendorId":"V-100",
                  "purchaseOrderNumber":"PO-1001",
                  "invoiceDate":"2026-12-01",
                  "currencyCode":"INR",
                  "lines":[{"poLineId":"LINE-1","description":"Paper","quantity":10,"unitPrice":100.00,"lineAmount":1000.00}],
                  "subtotal":1000.00,
                  "taxAmount":180.00,
                  "totalAmount":1180.00
                }
                """;
        MvcResult created = mvc.perform(post("/api/cases")
                        .header("Authorization", "Bearer " + requesterToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invoiceJson))
                .andExpect(status().isCreated())
                .andReturn();
        String caseId = capture(ID_PATTERN, created.getResponse().getContentAsString());
        String reviewerToken = login("reviewer", "test-reviewer-only");

        mvc.perform(post("/api/cases/{id}/review", caseId)
                        .header("Authorization", "Bearer " + reviewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"RETURN\",\"reason\":\" \"}"))
                .andExpect(status().isBadRequest());

        mvc.perform(get("/api/cases/{id}", caseId).header("Authorization", "Bearer " + requesterToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY_FOR_REVIEW"))
                .andExpect(jsonPath("$.events.length()").value(1));
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andReturn();
        return capture(TOKEN_PATTERN, result.getResponse().getContentAsString());
    }

    private static String capture(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        if (!matcher.find()) {
            throw new AssertionError("Expected value was not present in JSON response.");
        }
        return matcher.group(1);
    }
}
