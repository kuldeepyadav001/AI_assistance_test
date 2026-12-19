package ai.arena.apagent.cases;

public class CaseNotFoundException extends RuntimeException {
    public CaseNotFoundException(String id) {
        super("Case not found: " + id);
    }
}
