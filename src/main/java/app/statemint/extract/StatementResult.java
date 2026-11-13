package app.statemint.extract;

import java.util.List;

/**
 * What the API returns for one statement. {@code extractedBy} is "ai" or "rules"; {@code llmOutput} is the model's
 * raw reply when AI was used. Nothing here is stored on the server.
 */
public record StatementResult(String fileName, int pages, boolean encrypted, String extractedBy, String model,
                              Fields fields, List<Transaction> transactions, Reconciliation reconciliation,
                              List<String> warnings, String llmOutput, String textPreview, long processingMs) {}
