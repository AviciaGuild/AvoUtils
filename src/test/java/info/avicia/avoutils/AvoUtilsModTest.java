package info.avicia.avoutils;

import info.avicia.avoutils.core.AvoFeature;
import info.avicia.avoutils.core.config.ModConfig;
import info.avicia.avoutils.core.util.WynncraftServerPolicy.Scope;
import info.avicia.avoutils.testutil.LogCapture;
import info.avicia.avoutils.testutil.TestReflection;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class AvoUtilsModTest {

    /** Writes down what it was called for, and fails every time if {@code error} is set. */
    private static class RecordingFeature implements AvoFeature {
        final List<String> calls = new ArrayList<>();
        Error error;

        void call(String name) {
            calls.add(name);
            if (error != null) {
                throw error;
            }
        }

        @Override
        public void initialize(ModConfig config) {
            call("initialize");
        }

        @Override
        public void onServerScopeChanged(Scope newScope) {
            call("scope " + newScope);
        }
    }

    private static final class First extends RecordingFeature {}

    private static final class Second extends RecordingFeature {}

    private final AvoUtilsMod mod = new AvoUtilsMod();
    private final First first = new First();
    private final Second second = new Second();

    @Test
    void aFeatureThatCannotStartIsLeftOutAndTheOthersStart() {
        first.error = new NoSuchMethodError("gone since the last game update");

        try (LogCapture log = new LogCapture()) {
            mod.startFeature(() -> first);
            mod.startFeature(() -> {
                throw new NoClassDefFoundError("already in its constructor");
            });
            mod.startFeature(() -> second);
            assertEquals(2, log.messages().size(), log.messages().toString());
        }

        assertNull(mod.getFeature(First.class));
        assertSame(second, mod.getFeature(Second.class));
        assertEquals(List.of("initialize"), second.calls);
    }

    @Test
    void aFeatureThatFailsLaterDoesNotStopTheOthers() {
        mod.startFeature(() -> first);
        mod.startFeature(() -> second);
        first.error = new NoClassDefFoundError("gone since the last game update");

        try (LogCapture log = new LogCapture()) {
            mod.withFeature(First.class, feature -> feature.call("message"));
            mod.withFeature(Second.class, feature -> feature.call("message"));
            TestReflection.invoke(mod, "onServerScopeChanged", new Class<?>[] {Scope.class}, Scope.MAIN);
            assertEquals(List.of("[AvoUtils] Error in First", "[AvoUtils] Error in First"), log.messages());
        }

        assertEquals(List.of("initialize", "message", "scope MAIN"), first.calls);
        assertEquals(List.of("initialize", "message", "scope MAIN"), second.calls);
    }
}
