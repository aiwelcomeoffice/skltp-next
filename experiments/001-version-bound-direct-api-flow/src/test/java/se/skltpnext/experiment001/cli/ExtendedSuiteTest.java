package se.skltpnext.experiment001.cli;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;

class ExtendedSuiteTest {
    @Test
    void rejectsAmbiguousCommandsAndInvalidDerivedIdsBeforePreparation() {
        assertThrows(IllegalArgumentException.class, () -> ExperimentCli.execute(
                new String[]{"run-suite", "--class", "extended", "--run-id", "id", "--through-phase", "5"}));
        for (String id : new String[]{".", "..", "a".repeat(54), "a/b"}) {
            assertThrows(IllegalArgumentException.class, () -> ExperimentCli.execute(
                    new String[]{"run-suite", "--class", "extended", "--run-id", id}));
        }
    }
}
