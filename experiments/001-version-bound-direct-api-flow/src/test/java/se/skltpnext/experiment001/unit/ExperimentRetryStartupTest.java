package se.skltpnext.experiment001.unit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import se.skltpnext.experiment001.ExperimentConfig;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ExperimentRetryStartupTest {
    private static final List<String> FLAGS = List.of("-Djdk.httpclient.redirects.retrylimit=1",
            "-Djdk.httpclient.disableRetryConnect=true", "-Djdk.httpclient.enableAllMethodRetry=false");

    @Test @Timeout(30)
    void requiresExactlyThePinnedStartupFlagsInANewJvm() throws Exception {
        assertEquals(2, run(List.of()));
        assertEquals(0, run(FLAGS));
        assertEquals(2, run(FLAGS.subList(0, 2)));
        var conflicting = new ArrayList<>(FLAGS);
        conflicting.add("-Djdk.httpclient.redirects.retrylimit=2");
        assertEquals(2, run(conflicting));
    }

    private static int run(List<String> flags) throws Exception {
        var command = new ArrayList<String>();
        command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
        command.addAll(flags);
        command.add("-cp");
        command.add(System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")));
        command.add(Probe.class.getName());
        var builder = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD);
        builder.environment().remove("JAVA_TOOL_OPTIONS");
        builder.environment().remove("JDK_JAVA_OPTIONS");
        builder.environment().remove("_JAVA_OPTIONS");
        Process process = builder.start();
        if (!process.waitFor(10, TimeUnit.SECONDS)) { process.destroyForcibly(); return 99; }
        return process.exitValue();
    }

    public static final class Probe {
        public static void main(String[] args) {
            try { ExperimentConfig.requireNoRetryConfiguration(); }
            catch (ExperimentConfig.MissingRetryConfigurationException expected) { System.exit(2); }
        }
    }
}
