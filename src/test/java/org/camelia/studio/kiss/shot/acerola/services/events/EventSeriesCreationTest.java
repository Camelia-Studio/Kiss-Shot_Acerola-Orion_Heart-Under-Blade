package org.camelia.studio.kiss.shot.acerola.services.events;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventSeriesCreationTest {
    private final List<String> calls = new ArrayList<>();

    @Test
    void sessionsAreCreatedInOrder() {
        EventSeriesCreation.Result<String> result = run(List.of("1", "2", "3"), "", "");

        assertEquals(List.of("1", "2", "3"), result.events());
        assertTrue(result.failure().isEmpty());
        assertEquals(List.of("+1", "+2", "+3"), calls);
    }

    @Test
    void aFailureStopsTheSeriesAndRemovesWhatWasCreated() {
        EventSeriesCreation.Result<String> result = run(List.of("1", "2", "3", "4"), "3", "");

        assertEquals(List.of(), result.events());
        assertEquals("refus 3", result.failure().orElseThrow().getMessage());
        assertEquals(List.of("+1", "+2", "+3", "-1", "-2"), calls);
    }

    @Test
    void eventsThatCouldNotBeRemovedAreReported() {
        EventSeriesCreation.Result<String> result = run(List.of("1", "2", "3"), "3", "1");

        assertEquals(List.of("1"), result.events());
        assertTrue(result.failure().isPresent());
        assertTrue(calls.contains("-2"));
    }

    @Test
    void anExceptionThrownBeforeTheRequestIsHandledTheSameWay() {
        EventSeriesCreation.Result<String> result = new EventSeriesCreation<String, String>(
                session -> {
                    throw new IllegalStateException("permission");
                },
                event -> CompletableFuture.completedFuture(null)).run(List.of("1")).join();

        assertEquals("permission", result.failure().orElseThrow().getMessage());
    }

    private EventSeriesCreation.Result<String> run(List<String> sessions, String refused, String stuck) {
        return new EventSeriesCreation<String, String>(
                session -> {
                    calls.add("+" + session);
                    return session.equals(refused)
                            ? CompletableFuture.failedFuture(new IllegalStateException("refus " + session))
                            : CompletableFuture.completedFuture(session);
                },
                event -> {
                    calls.add("-" + event);
                    return event.equals(stuck)
                            ? CompletableFuture.failedFuture(new IllegalStateException("suppression"))
                            : CompletableFuture.completedFuture(null);
                }).run(sessions).join();
    }
}
