package org.camelia.studio.kiss.shot.acerola.services.events;

import net.dv8tion.jda.api.entities.Message;

import java.util.List;
import java.util.Optional;

/**
 * Série affichée en aperçu, en attente de confirmation par son auteur.
 */
public record EventSeriesDraft(
        String guildId,
        String authorId,
        String title,
        List<EventSeriesPlanner.Session> sessions,
        EventVenue venue,
        Optional<Message.Attachment> image
) {
    public EventSeriesDraft {
        sessions = List.copyOf(sessions);
    }
}
