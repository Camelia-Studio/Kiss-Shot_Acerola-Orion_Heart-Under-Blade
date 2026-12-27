package org.camelia.studio.kiss.shot.acerola.services.onboarding;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WelcomeTargetTest {
    @Test
    void theSystemChannelComesFirstThenAnotherWritableChannel() {
        assertEquals(
                List.of("système", "général"),
                WelcomeMessageSender.candidates("système", List.of("général", "système", "autre"), channel -> true));
    }

    @Test
    void unwritableOrMissingChannelsAreSkipped() {
        assertEquals(
                List.of("autre"),
                WelcomeMessageSender.candidates("système", List.of("système", "autre"), "autre"::equals));
        assertEquals(
                List.of("général"),
                WelcomeMessageSender.candidates(null, List.of("général"), channel -> true));
        assertEquals(
                List.of(),
                WelcomeMessageSender.candidates(null, List.of("général"), channel -> false));
    }

    @Test
    void theBackofficeLinkPointsToTheServer() {
        assertEquals(
                Optional.of("https://example.org/backoffice/serveurs/42"),
                BackofficeLink.forServer(" https://example.org/backoffice/ ", "42"));
    }

    @Test
    void anUnusableBackofficeAddressIsIgnored() {
        assertEquals(Optional.empty(), BackofficeLink.forServer(null, "42"));
        assertEquals(Optional.empty(), BackofficeLink.forServer("", "42"));
        assertEquals(Optional.empty(), BackofficeLink.forServer("example.org/backoffice", "42"));
    }
}
