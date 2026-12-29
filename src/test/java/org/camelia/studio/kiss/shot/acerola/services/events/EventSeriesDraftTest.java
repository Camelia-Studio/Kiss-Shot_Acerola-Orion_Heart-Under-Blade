package org.camelia.studio.kiss.shot.acerola.services.events;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.MessageTopLevelComponent;
import net.dv8tion.jda.api.components.container.Container;
import net.dv8tion.jda.api.components.mediagallery.MediaGallery;
import net.dv8tion.jda.api.components.textdisplay.TextDisplay;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import org.camelia.studio.kiss.shot.acerola.commands.events.SeriesCommand;
import org.camelia.studio.kiss.shot.acerola.models.ModuleResourcePurpose;
import org.camelia.studio.kiss.shot.acerola.models.ModuleSetting;
import org.camelia.studio.kiss.shot.acerola.models.ModuleStatus;
import org.camelia.studio.kiss.shot.acerola.models.ModuleType;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.services.configuration.ModuleConfiguration;
import org.camelia.studio.kiss.shot.acerola.services.moderation.ApiDefaults;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventSeriesDraftTest {
    private Instant now = Instant.parse("2026-12-27T12:00:00Z");
    private final EventSeriesDrafts drafts = new EventSeriesDrafts(new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    });

    @Test
    void aDraftCanOnlyBeUsedOnceByItsAuthor() {
        String id = drafts.add(draft(1));

        assertTrue(drafts.take(id, "guild", "someone").isEmpty());
        assertTrue(drafts.take(id, "other", "author").isEmpty());
        assertTrue(drafts.take(id, "guild", "author").isPresent());
        assertTrue(drafts.take(id, "guild", "author").isEmpty());
    }

    @Test
    void aDraftExpires() {
        String id = drafts.add(draft(1));
        now = now.plus(EventSeriesDrafts.LIFETIME);

        assertTrue(drafts.take(id, "guild", "author").isEmpty());
    }

    @Test
    void theCommandVenueReplacesTheServerOne() {
        EventSeriesSettings channel = settings(Set.of("1"), "");
        EventSeriesSettings text = settings(Set.of(), "Chez nous");

        assertEquals("<#1>", EventVenue.choose(Optional.empty(), "", channel).display());
        assertEquals("Ailleurs", EventVenue.choose(Optional.empty(), " Ailleurs ", channel).display());
        assertEquals("Chez nous", EventVenue.choose(Optional.empty(), "", text).display());
        assertEquals("<#2>", EventVenue.choose(Optional.of("2"), "", text).display());
    }

    @Test
    void aVenueIsRequiredAndUnique() {
        assertThrows(IllegalArgumentException.class, () ->
                EventVenue.choose(Optional.empty(), "", settings(Set.of(), "")));
        assertThrows(IllegalArgumentException.class, () ->
                EventVenue.choose(Optional.of("2"), "Ailleurs", settings(Set.of(), "")));
    }

    /**
     * Pire cas : le nombre maximal de séances avec les textes les plus longs doit tenir dans les messages.
     */
    @Test
    void theLongestSeriesFitsInItsMessages() {
        EventSeriesDraft draft = draft(EventSeriesPlanner.MAX_SESSIONS);
        String url = "https://discord.com/events/" + "9".repeat(20) + "/" + "9".repeat(20);

        MessageEmbed preview = assertDoesNotThrow(() ->
                EventSeriesMessages.preview(ServerLocale.FRENCH, draft, settings(Set.of(), "Chez nous")));
        List<MessageTopLevelComponent> announcement = assertDoesNotThrow(() -> EventSeriesMessages.announcement(
                ServerLocale.FRENCH, draft, "p".repeat(2000),Collections.nCopies(EventSeriesPlanner.MAX_SESSIONS, url), null));

        assertTrue(preview.isSendable());
        List<String> texts = texts(announcement);
        assertTrue(texts.stream().mapToInt(String::length).sum() <= EventSeriesMessages.MAX_TEXT_LENGTH);
        assertEquals(EventSeriesPlanner.MAX_SESSIONS, texts.stream()
                .flatMap(String::lines)
                .filter(line -> line.contains("](" + url + ") — <t:"))
                .count());
    }

    @Test
    void theAnnouncementEndsWithTheImageOutsideTheContainer() {
        String image = "https://cdn.discordapp.com/guild-events/1/abc.png";

        List<MessageTopLevelComponent> announcement = EventSeriesMessages.announcement(
                ServerLocale.FRENCH, draft(1), "Ping",List.of("https://discord.com/events/1/2"), image);

        assertEquals("Ping", ((TextDisplay) announcement.getFirst()).getContent());
        assertTrue(texts(announcement).contains("d".repeat(1000)));
        assertEquals(image, ((MediaGallery) announcement.getLast()).getItems().getFirst().getUrl());
    }

    private static List<String> texts(List<MessageTopLevelComponent> message) {
        return message.stream()
                .flatMap(component -> component instanceof Container container
                        ? container.getComponents().stream().map(child -> child.asTextDisplay().getContent())
                        : component instanceof TextDisplay text ? Stream.of(text.getContent()) : Stream.empty())
                .toList();
    }

    @Test
    void thePreviewShowsTheDurationOfTheSeriesRatherThanTheServerOne() {
        EventSeriesDraft draft = new EventSeriesDraft(
                "guild",
                "author",
                "Titre",
                "",
                List.of(new EventSeriesPlanner.Session("nom", "Ép. 01", "", now, now.plus(Duration.ofMinutes(90)))),
                new EventVenue(Optional.empty(), "Chez nous"),
                Optional.empty());

        assertTrue(EventSeriesMessages.preview(ServerLocale.FRENCH, draft, settings(Set.of(), "")).getFields().stream()
                .anyMatch(field -> "Durée".equals(field.getName()) && "90 min".equals(field.getValue())));
    }

    @Test
    void theAnnouncementTextMentionsTheRoleAndTheTitle() {
        Optional<String> role = Optional.of("42");

        assertEquals("Hey <@&42> ! Voici Frieren.",
                EventSeriesMessages.announcementText("Hey {role} ! Voici {titre}.", "Frieren", role));
        assertEquals("Hey ! Voici Frieren.",
                EventSeriesMessages.announcementText("Hey {role} ! Voici {titre}.", "Frieren", Optional.empty()));
        assertEquals("<@&42> Bonjour", EventSeriesMessages.announcementText("Bonjour", "Frieren", role));
        assertEquals("<@&42>", EventSeriesMessages.announcementText("", "Frieren", role));
        assertEquals("", EventSeriesMessages.announcementText("", "Frieren", Optional.empty()));
        assertEquals(2000, EventSeriesMessages.announcementText(
                "{titre}".repeat(71), "T".repeat(90), role).length());
    }

    @Test
    void aSiteWithoutTheAnnouncementMessageIsStillSupported() {
        Map<ModuleSetting, String> values = new HashMap<>(ApiDefaults.settings(ModuleType.EVENT_SERIES));
        values.remove(ModuleSetting.EVENT_SERIES_ANNOUNCEMENT_MESSAGE);

        assertEquals("", EventSeriesSettings.from(new ModuleConfiguration(
                ModuleType.EVENT_SERIES, ModuleStatus.ACTIVE, null, null, Map.of(), Map.of(), values))
                .announcementMessage());
    }

    @Test
    void theCommandIsAcceptedByDiscordRulesAndReserved() {
        SeriesCommand command = new SeriesCommand();

        assertDoesNotThrow(() -> Commands.slash(command.getName(), command.getDescription())
                .addOptions(command.getOptions()));
        assertEquals(Set.of(Permission.CREATE_SCHEDULED_EVENTS), command.requiredPermissions());
        assertEquals(Optional.of(ModuleType.EVENT_SERIES), command.requiredModule());
    }

    private EventSeriesDraft draft(int sessions) {
        return new EventSeriesDraft(
                "guild",
                "author",
                "T".repeat(60),
                "d".repeat(1000),
                IntStream.range(0, sessions)
                        .mapToObj(index -> new EventSeriesPlanner.Session(
                                "nom", "L".repeat(20) + " 9999 à 9999", "d".repeat(1000), now, now.plus(Duration.ofHours(2))))
                        .toList(),
                new EventVenue(Optional.empty(), "v".repeat(100)),
                Optional.empty());
    }

    private static EventSeriesSettings settings(Set<String> venue, String location) {
        return EventSeriesSettings.from(new ModuleConfiguration(
                ModuleType.EVENT_SERIES,
                ModuleStatus.ACTIVE,
                null,
                null,
                Map.of(),
                Map.of(ModuleResourcePurpose.VENUE, venue),
                ApiDefaults.settings(ModuleType.EVENT_SERIES))
                .withSettings(Map.of(ModuleSetting.EVENT_SERIES_LOCATION, location)));
    }
}
