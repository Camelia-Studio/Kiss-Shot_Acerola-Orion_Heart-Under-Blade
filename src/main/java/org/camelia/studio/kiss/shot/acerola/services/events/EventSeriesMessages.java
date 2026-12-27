package org.camelia.studio.kiss.shot.acerola.services.events;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.utils.TimeFormat;

import java.time.Duration;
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
    private static final String ROLE_PLACEHOLDER = "{role}";
    private static final String TITLE_PLACEHOLDER = "{titre}";

    private EventSeriesMessages() {
    }

    public static MessageEmbed preview(EventSeriesDraft draft, EventSeriesSettings settings) {
        EventSeriesPlanner.Session first = draft.sessions().getFirst();
        EmbedBuilder embed = new EmbedBuilder()
                .setTitle("Aperçu — " + draft.title())
                .setColor(COLOR)
                .setDescription(draft.sessions().stream()
                        .map(session -> line("**" + session.parts() + "**", session))
                        .collect(Collectors.joining("\n")))
                .addField("Lieu", draft.venue().display(), true)
                .addField("Durée", Duration.between(first.start(), first.end()).toMinutes() + " min", true)
                .addField("Annonce", announcementSummary(draft, settings), false)
                .setFooter("Rien n'est créé avant votre confirmation. Cet aperçu expire dans "
                        + EventSeriesDrafts.LIFETIME.toMinutes() + " minutes.");
        if (!first.description().isEmpty()) {
            embed.addField("Description", first.description(), false);
        }
        draft.image().map(Message.Attachment::getUrl).ifPresent(embed::setImage);
        return embed.build();
    }

    public static ActionRow confirmation(String draftId, int sessions) {
        return ActionRow.of(
                Button.success(
                        CREATE_PREFIX + draftId,
                        sessions == 1 ? "Créer l'événement" : "Créer les " + sessions + " événements"),
                Button.secondary(CANCEL_PREFIX + draftId, "Annuler"));
    }

    /**
     * @param urls     liens des événements, dans l'ordre des séances
     * @param imageUrl illustration hébergée par Discord, ou {@code null}
     */
    public static MessageEmbed announcement(EventSeriesDraft draft, List<String> urls, String imageUrl) {
        return new EmbedBuilder()
                .setTitle(draft.title())
                .setColor(COLOR)
                .setDescription(IntStream.range(0, draft.sessions().size())
                        .mapToObj(index -> {
                            EventSeriesPlanner.Session session = draft.sessions().get(index);
                            return line("[" + session.parts() + "](" + urls.get(index) + ")", session);
                        })
                        .collect(Collectors.joining("\n")))
                .addField("Lieu", draft.venue().display(), false)
                .setImage(imageUrl)
                .build();
    }

    // Discord affiche ces dates dans le fuseau de chaque lecteur.
    private static String line(String label, EventSeriesPlanner.Session session) {
        return label + " — " + TimeFormat.DATE_TIME_LONG.format(session.start());
    }

    private static String announcementSummary(EventSeriesDraft draft, EventSeriesSettings settings) {
        if (settings.announcementChannelId().isEmpty()) {
            return "Aucune";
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
