package org.camelia.studio.kiss.shot.acerola.services.events;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Icon;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.ScheduledEvent;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import net.dv8tion.jda.api.requests.restaction.ScheduledEventAction;
import net.dv8tion.jda.api.utils.ImageProxy;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.services.ServerLocales;
import org.camelia.studio.kiss.shot.acerola.services.configuration.LogChannelResolver;
import org.camelia.studio.kiss.shot.acerola.utils.Messages;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

/**
 * Crée sur Discord une série confirmée, puis l'annonce si le serveur a réglé un salon pour cela.
 */
public class EventSeriesService {
    private static final Logger logger = LoggerFactory.getLogger(EventSeriesService.class);
    // Limite de Discord, événements programmés et en cours confondus.
    private static final int MAX_EVENTS_PER_GUILD = 100;
    // Sans taille demandée, Discord peut ne servir qu'une vignette, que l'annonce n'agrandit pas.
    private static final int ANNOUNCEMENT_IMAGE_SIZE = 1024;

    /**
     * @return le compte rendu destiné à l'auteur de la commande
     */
    public CompletableFuture<String> create(Guild guild, EventSeriesDraft draft, EventSeriesSettings settings) {
        ServerLocale locale = ServerLocales.of(guild);
        if (!draft.sessions().getFirst().start().isAfter(Instant.now())) {
            return CompletableFuture.completedFuture(Messages.get(locale, "series.report.past"));
        }
        GuildChannel venue = null;
        if (draft.venue().channelId().isPresent()) {
            venue = guild.getGuildChannelById(draft.venue().channelId().get());
            if (venue == null || !guild.getSelfMember().hasPermission(
                    venue, EventSeriesSettings.venuePermissions(venue.getType()))) {
                return CompletableFuture.completedFuture(Messages.get(locale, "series.report.venue-lost"));
            }
        }

        GuildChannel venueChannel = venue;
        return guild.retrieveScheduledEvents().submit().thenCompose(events -> {
            long planned = events.stream().filter(EventSeriesService::countsTowardsLimit).count();
            if (planned + draft.sessions().size() > MAX_EVENTS_PER_GUILD) {
                return CompletableFuture.completedFuture(
                        Messages.get(locale, "series.report.limit", planned, MAX_EVENTS_PER_GUILD));
            }
            return downloadImage(draft.image()).thenCompose(image -> new EventSeriesCreation<>(
                    (EventSeriesPlanner.Session session) ->
                            action(guild, draft, venueChannel, session, image).submit(),
                    (ScheduledEvent event) -> event.delete().submit())
                    .run(draft.sessions())
                    .thenCompose(result -> result.failure().isPresent()
                            ? CompletableFuture.completedFuture(failureReport(locale, guild, result))
                            : announce(locale, guild, draft, settings, result.events())));
        });
    }

    private static boolean countsTowardsLimit(ScheduledEvent event) {
        return event.getStatus() == ScheduledEvent.Status.SCHEDULED
                || event.getStatus() == ScheduledEvent.Status.ACTIVE;
    }

    private static CompletableFuture<Optional<Icon>> downloadImage(Optional<Message.Attachment> image) {
        if (image.isEmpty()) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        Icon.IconType type = Icon.IconType.fromMIME(image.get().getContentType());
        return image.get().getProxy().download().thenApply(stream -> {
            try (InputStream content = stream) {
                return Optional.of(Icon.from(content, type));
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            }
        });
    }

    private static ScheduledEventAction action(
            Guild guild,
            EventSeriesDraft draft,
            GuildChannel venue,
            EventSeriesPlanner.Session session,
            Optional<Icon> image
    ) {
        OffsetDateTime start = session.start().atOffset(ZoneOffset.UTC);
        OffsetDateTime end = session.end().atOffset(ZoneOffset.UTC);
        ScheduledEventAction action = venue == null
                ? guild.createScheduledEvent(session.name(), draft.venue().location(), start, end)
                : guild.createScheduledEvent(session.name(), venue, start).setEndTime(end);
        if (!session.description().isEmpty()) {
            action = action.setDescription(session.description());
        }
        if (image.isPresent()) {
            action = action.setImage(image.get());
        }
        return action;
    }

    private static String failureReport(
            ServerLocale locale, Guild guild, EventSeriesCreation.Result<ScheduledEvent> result) {
        logger.error("Création d'une série interrompue sur le serveur {}", guild.getId(), result.failure().get());
        if (result.events().isEmpty()) {
            return Messages.get(locale, "series.report.rolled-back");
        }
        return Messages.get(locale, "series.report.partial") + "\n"
                + result.events().stream().map(ScheduledEvent::getJumpUrl).collect(Collectors.joining("\n"));
    }

    private static CompletableFuture<String> announce(
            ServerLocale locale,
            Guild guild,
            EventSeriesDraft draft,
            EventSeriesSettings settings,
            List<ScheduledEvent> events
    ) {
        String created = events.size() == 1
                ? Messages.get(locale, "series.report.created-one")
                : Messages.get(locale, "series.report.created-many", events.size());
        if (settings.announcementChannelId().isEmpty()) {
            return CompletableFuture.completedFuture(created);
        }
        // À partir d'ici la série existe : un problème d'annonce ne doit pas la faire passer pour un échec.
        String channelId = settings.announcementChannelId().get();
        return CompletableFuture.completedFuture(channelId)
                .thenCompose(id -> LogChannelResolver.getInstance().resolve(guild, id))
                .thenCompose(channel -> send(
                        locale,
                        guild,
                        channel.orElseThrow(() -> new IllegalStateException("Salon d'annonce introuvable")),
                        draft,
                        settings,
                        events))
                .handle((pinged, error) -> {
                    if (error != null) {
                        logger.warn("Annonce d'une série impossible sur le serveur {}", guild.getId(), error);
                        return created + " " + Messages.get(locale, "series.report.announce-failed", channelId);
                    }
                    return created + " " + Messages.get(locale, "series.report.announced", channelId)
                            + (pinged ? "" : " " + Messages.get(locale, "series.report.not-pinged"));
                });
    }

    /**
     * @return faux si un rôle est réglé mais que Discord ne le notifiera pas
     */
    private static CompletableFuture<Boolean> send(
            ServerLocale locale,
            Guild guild,
            GuildMessageChannel channel,
            EventSeriesDraft draft,
            EventSeriesSettings settings,
            List<ScheduledEvent> events
    ) {
        Role role = settings.mentionedRoleId().map(guild::getRoleById).orElse(null);
        String text = EventSeriesMessages.announcementText(
                settings.announcementMessage(), draft.title(), Optional.ofNullable(role).map(Role::getId));
        ImageProxy image = events.getFirst().getImage();
        MessageCreateAction message = channel.sendMessageComponents(EventSeriesMessages.announcement(
                        locale,
                        draft,
                        text,
                        events.stream().map(ScheduledEvent::getJumpUrl).toList(),
                        image == null ? null : image.getUrl(ANNOUNCEMENT_IMAGE_SIZE)))
                .useComponentsV2()
                .setAllowedMentions(List.of());
        if (role == null) {
            return message.submit().thenApply(ignored -> settings.mentionedRoleId().isEmpty());
        }
        // Seul le rôle réglé est notifié, quoi que contiennent le message ou le titre.
        boolean pinged = role.isMentionable()
                || guild.getSelfMember().hasPermission(channel, Permission.MESSAGE_MENTION_EVERYONE);
        return message.mentionRoles(role.getId()).submit().thenApply(ignored -> pinged);
    }
}
