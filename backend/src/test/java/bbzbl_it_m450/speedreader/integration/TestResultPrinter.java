package bbzbl_it_m450.speedreader.integration;

import java.util.Optional;

import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.TestWatcher;

/**
 * Prints one line per integration test with its result and @DisplayName (test ID), e.g.
 * {@code [RESULT] PASSED  T-021 Fremdschlüssel: Session ohne gültigen User}.
 * Maven itself only prints class names; this line is what the screenshots for the Testkonzept show.
 * Output only - it does not change how a test runs or whether it passes.
 */
class TestResultPrinter implements TestWatcher {

    @Override
    public void testSuccessful(ExtensionContext context) {
        print("PASSED ", context, null);
    }

    @Override
    public void testFailed(ExtensionContext context, Throwable cause) {
        print("FAILED ", context, cause);
    }

    @Override
    public void testAborted(ExtensionContext context, Throwable cause) {
        print("ABORTED", context, cause);
    }

    @Override
    public void testDisabled(ExtensionContext context, Optional<String> reason) {
        System.out.println("[RESULT] DISABLED " + context.getDisplayName() + reason.map(r -> " (" + r + ")").orElse(""));
    }

    private static void print(String status, ExtensionContext context, Throwable cause) {
        String line = "[RESULT] " + status + " " + context.getDisplayName();
        if (cause != null) {
            line += System.lineSeparator() + "         -> " + cause.getClass().getSimpleName() + ": " + firstLine(cause.getMessage());
        }
        System.out.println(line);
    }

    private static String firstLine(String message) {
        return message == null ? "" : message.strip().lines().findFirst().orElse("");
    }
}
