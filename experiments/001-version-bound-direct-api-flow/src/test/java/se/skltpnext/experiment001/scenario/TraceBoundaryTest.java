package se.skltpnext.experiment001.scenario;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.propagation.TextMapGetter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import se.skltpnext.experiment001.telemetry.TelemetryRecorder;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TraceBoundaryTest {
    @TempDir Path root;
    private static final String PARENT = "00-11111111111111111111111111111111-2222222222222222-01";

    @Test
    void validVendorEntriesAreRemovedByLocalPolicy() {
        String state = "first=E001-TRACE-A-2222222222222222,second=E001-TRACE-B-2222222222222222";
        var incoming = Map.of("traceparent", PARENT, "tracestate", state);
        TextMapGetter<Map<String, String>> getter = Map::get;
        var context = W3CTraceContextPropagator.getInstance().extract(Context.root(), incoming, getter);
        assertEquals(2, Span.fromContext(context).getSpanContext().getTraceState().size());
        try (var telemetry = new TelemetryRecorder(root, "test", "ordinary", "clean", "producer")) {
            Span span = telemetry.startServerSpan(Map.of("Traceparent", List.of(PARENT), "TraceState", List.of(state)));
            var outbound = new HashMap<String, String>();
            telemetry.inject(Context.root().with(span), outbound);
            assertTrue(span.getSpanContext().getTraceState().isEmpty());
            assertEquals(Map.of("traceparent", "00-" + "1".repeat(32) + "-" + span.getSpanContext().getSpanId()
                    + "-01"), outbound);
            span.end();
        }
    }

    @Test
    void ambiguousOrInvalidParentCannotInheritAmbientContext() {
        try (var telemetry = new TelemetryRecorder(root, "test", "ordinary", "clean", "producer")) {
            Span ambient = telemetry.startConsumerSpan(PARENT);
            try (var _ = ambient.makeCurrent()) {
                for (var values : List.of(List.of(PARENT, PARENT), List.of(PARENT.replace('2', '0')), List.of(""))) {
                    var span = telemetry.startServerSpan(Map.of("traceparent", values));
                    assertNotEquals(ambient.getSpanContext().getTraceId(), span.getSpanContext().getTraceId());
                    assertTrue(span.getSpanContext().isValid());
                    span.end();
                }
            }
            ambient.end();
        }
    }
}
