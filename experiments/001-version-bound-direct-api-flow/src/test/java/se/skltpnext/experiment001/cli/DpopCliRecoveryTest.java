package se.skltpnext.experiment001.cli;

import org.junit.jupiter.api.Test;

import java.net.http.HttpTimeoutException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DpopCliRecoveryTest {
    @Test
    void continuesAfterTimeoutAndKeepsTheRunInconclusive() throws Exception {
        var actions = new ArrayList<String>();
        int exit = ExperimentCli.runDpopVariants(List.of("token-missing", "token-invalid-time"), variant -> {
            actions.add(variant);
            if (variant.equals("token-missing")) throw new HttpTimeoutException("synthetic timeout");
            return "pass";
        }, () -> actions.add("reset"));

        assertEquals(2, exit);
        assertEquals(List.of("token-missing", "reset", "token-invalid-time"), actions);
    }

    @Test
    void stopsWhenTheEnvironmentCannotBeReset() throws Exception {
        var attempted = new ArrayList<String>();
        int exit = ExperimentCli.runDpopVariants(List.of("token-missing", "token-invalid-time"), variant -> {
            attempted.add(variant);
            throw new HttpTimeoutException("synthetic timeout");
        }, () -> { throw new IllegalStateException("synthetic reset failure"); });

        assertEquals(2, exit);
        assertEquals(List.of("token-missing"), attempted);
    }
}
