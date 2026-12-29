package org.camelia.studio.kiss.shot.acerola.services.events;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.components.MessageTopLevelComponent;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.container.Container;
import net.dv8tion.jda.api.components.container.ContainerChildComponent;
import net.dv8tion.jda.api.components.mediagallery.MediaGallery;
import net.dv8tion.jda.api.components.mediagallery.MediaGalleryItem;
import net.dv8tion.jda.api.components.textdisplay.TextDisplay;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.utils.MarkdownSanitizer;
import net.dv8tion.jda.api.utils.TimeFormat;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.utils.Messages;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Messages d'une série : aperçu avant création, puis annonce.
 */
public final class EventSeriesMessages {
    public static final String CREATE_PREFIX = "series:create:";
    public static final String CANCEL_PREFIX = "series:cancel:";
    private static final int COLOR = 0xF39C12;
    // Limite Discord du texte d'un message en Components V2.
    static final int MAX_TEXT_LENGTH = 4000;
    private static final String ROLE_PLACEHOLDER = "{role}";
    private static final String TITLE_PLACEHOLDER = "{titre}";

    private EventSeriesMessages() {
    }

    public static MessageEmbed preview(ServerLocale locale, EventSeriesDraft draft, EventSeriesSettings settings) {
        EventSeriesPlanner.Session first = draft.sessions().getFirst();
        EmbedBuilder embed = new EmbedBuilder()
                .setTitle(Messages.get(locale, "series.preview.title", draft.title()))
                .setColor(COLOR)
                .setDescription(draft.sessions().stream()
                        .map(session -> line("**" + session.parts() + "**", session))
                        .collect(Collectors.joining("\n")))
                .addField(Messages.get(locale, "series.preview.venue"), draft.venue().display(), true)
                .addField(Messages.get(locale, "series.preview.duration"),
                        Messages.get(locale, "series.preview.duration-value",
                                Duration.between(first.start(), first.end()).toMinutes()),
                        true)
                .addField(Messages.get(locale, "series.preview.announcement"),
                        announcementSummary(locale, draft, settings), false)
                .setFooter(Messages.get(
                        locale, "series.preview.footer", EventSeriesDrafts.LIFETIME.toMinutes()));
        if (!first.description().isEmpty()) {
            embed.addField(Messages.get(locale, "series.preview.description"), first.description(), false);
        }
        draft.image().map(Message.Attachment::getUrl).ifPresent(embed::setImage);
        return embed.build();
    }

    public static ActionRow confirmation(ServerLocale locale, String draftId, int sessions) {
        return ActionRow.of(
                Button.success(
                        CREATE_PREFIX + draftId,
                        sessions == 1
                                ? Messages.get(locale, "series.button.create-one")
                                : Messages.get(locale, "series.button.create-many", sessions)),
                Button.secondary(CANCEL_PREFIX + draftId, Messages.get(locale, "series.button.cancel")));
    }

    /**
     * Annonce en Components V2 : le message du serveur, l'encadré des séances, puis l'illustration
     * sur toute la largeur.
     *
     * @param text     message du serveur, vide s'il n'y en a pas
     * @param urls     liens des événements, dans l'ordre des séances
     * @param imageUrl illustration hébergée par Discord, ou {@code null}
     */
    public static List<MessageTopLevelComponent> announcement(
            ServerLocale locale,
            EventSeriesDraft draft,
            String text,
            List<String> urls,
            String imageUrl
    ) {
        String title = "## " + MarkdownSanitizer.escape(draft.title());
        String sessions = IntStream.range(0, draft.sessions().size())
                .mapToObj(index -> {
                    EventSeriesPlanner.Session session = draft.sessions().get(index);
                    return line("[" + session.parts() + "](" + urls.get(index) + ")", session);
                })
                .collect(Collectors.joining("\n"));
        String venue = "**" + Messages.get(locale, "series.announcement.venue") + "**\n" + draft.venue().display();

        // Discord limite le texte du message entier : les séances passent d'abord, la description en dernier.
        int remaining = MAX_TEXT_LENGTH - title.length() - sessions.length() - venue.length();
        String intro = text.isEmpty() ? "" : truncate(text, remaining);
        remaining -= intro.length();

        List<ContainerChildComponent> children = new ArrayList<>();
        children.add(TextDisplay.of(title));
        if (!draft.description().isEmpty() && remaining > 0) {
            children.add(TextDisplay.of(truncate(draft.description(), remaining)));
        }
        children.add(TextDisplay.of(sessions));
        children.add(TextDisplay.of(venue));

        List<MessageTopLevelComponent> message = new ArrayList<>();
        if (!intro.isEmpty()) {
            message.add(TextDisplay.of(intro));
        }
        message.add(Container.of(children).withAccentColor(COLOR));
        if (imageUrl != null) {
            message.add(MediaGallery.of(MediaGalleryItem.fromUrl(imageUrl)));
        }
        return message;
    }

    // Discord affiche ces dates dans le fuseau de chaque lecteur.
    private static String line(String label, EventSeriesPlanner.Session session) {
        return label + " — " + TimeFormat.DATE_TIME_LONG.format(session.start());
    }

    private static String announcementSummary(
            ServerLocale locale, EventSeriesDraft draft, EventSeriesSettings settings) {
        if (settings.announcementChannelId().isEmpty()) {
            return Messages.get(locale, "series.preview.no-announcement");
        }
        String channel = "<#" + settings.announcementChannelId().get() + ">";
        String text = announcementText(settings.announcementMessage(), draft.title(), settings.mentionedRoleId());
        return truncate(text.isEmpty() ? channel : channel + "\n" + text, MessageEmbed.VALUE_MAX_LENGTH);
    }

    /**
     * Message publié au-dessus de la liste des séances, vide s'il n'y a ni texte ni rôle.
     * Un rôle réglé est toujours mentionné, même si le texte a oublié {@code {role}}.
     */
    public static String announcementText(String template, String title, Optional<String> roleId) {
        String text = template;
        if (roleId.isEmpty()) {
            // « Hey {role} ! » devient « Hey ! », sans espace en double.
            text = text.replace(" " + ROLE_PLACEHOLDER, "").replace(ROLE_PLACEHOLDER, "");
        } else {
            String mention = "<@&" + roleId.get() + ">";
            text = text.contains(ROLE_PLACEHOLDER)
                    ? text.replace(ROLE_PLACEHOLDER, mention)
                    : mention + " " + text;
        }
        return truncate(text.replace(TITLE_PLACEHOLDER, title).strip(), Message.MAX_CONTENT_LENGTH);
    }

    private static String truncate(String text, int maximum) {
        return text.length() <= maximum ? text : text.substring(0, maximum - 1) + "…";
    }
}
