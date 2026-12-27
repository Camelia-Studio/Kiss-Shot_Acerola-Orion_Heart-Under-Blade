package org.camelia.studio.kiss.shot.acerola.services.events;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import org.camelia.studio.kiss.shot.acerola.models.ModuleResourcePurpose;
import org.camelia.studio.kiss.shot.acerola.models.ModuleSetting;
import org.camelia.studio.kiss.shot.acerola.services.configuration.ModuleConfiguration;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Réglages d'un serveur pour ses séries d'événements. Les textes facultatifs sont vides quand rien n'est réglé.
 */
public record EventSeriesSettings(
        int intervalDays,
        LocalTime startTime,
        ZoneId timezone,
        Duration duration,
        String partLabel,
        String keyword,
        String location,
        String announcementMessage,
        Optional<String> venueChannelId,
        Optional<String> announcementChannelId,
        Optional<String> mentionedRoleId
) {
    /**
     * @throws IllegalArgumentException si l'API renvoie un réglage manquant ou illisible
     */
    public static EventSeriesSettings from(ModuleConfiguration configuration) {
        Map<ModuleSetting, String> values = configuration.settings();
        return new EventSeriesSettings(
                positiveInt(values, ModuleSetting.EVENT_SERIES_INTERVAL_DAYS),
                startTime(values),
                timezone(values),
                Duration.ofMinutes(positiveInt(values, ModuleSetting.EVENT_SERIES_DURATION_MINUTES)),
                required(values, ModuleSetting.EVENT_SERIES_PART_LABEL),
                required(values, ModuleSetting.EVENT_SERIES_KEYWORD),
                required(values, ModuleSetting.EVENT_SERIES_LOCATION),
                // Absent tant que le site n'est pas à jour : l'annonce garde alors la seule mention.
                values.getOrDefault(ModuleSetting.EVENT_SERIES_ANNOUNCEMENT_MESSAGE, ""),
                single(configuration.channels(ModuleResourcePurpose.VENUE)),
                single(configuration.channels(ModuleResourcePurpose.ANNOUNCEMENT)),
                single(configuration.roles(ModuleResourcePurpose.TARGET)));
    }

    /**
     * Permissions que Discord exige dans le salon pour y programmer un événement : une conférence
     * demande d'en être modérateur.
     */
    public static Permission[] venuePermissions(ChannelType type) {
        return type == ChannelType.STAGE
                ? new Permission[]{
                        Permission.VIEW_CHANNEL,
                        Permission.CREATE_SCHEDULED_EVENTS,
                        Permission.MANAGE_CHANNEL,
                        Permission.VOICE_MUTE_OTHERS,
                        Permission.VOICE_MOVE_OTHERS}
                : new Permission[]{
                        Permission.VIEW_CHANNEL,
                        Permission.CREATE_SCHEDULED_EVENTS,
                        Permission.VOICE_CONNECT};
    }

    private static Optional<String> single(Set<String> ids) {
        if (ids.size() > 1) {
            throw new IllegalArgumentException("Un seul salon ou rôle est possible par usage");
        }
        return ids.stream().findFirst();
    }

    private static LocalTime startTime(Map<ModuleSetting, String> values) {
        try {
            return LocalTime.parse(required(values, ModuleSetting.EVENT_SERIES_START_TIME));
        } catch (DateTimeException exception) {
            throw new IllegalArgumentException("L'heure de début des séances est invalide", exception);
        }
    }

    private static ZoneId timezone(Map<ModuleSetting, String> values) {
        try {
            return ZoneId.of(required(values, ModuleSetting.EVENT_SERIES_TIMEZONE));
        } catch (DateTimeException exception) {
            throw new IllegalArgumentException("Le fuseau horaire est inconnu du bot", exception);
        }
    }

    private static int positiveInt(Map<ModuleSetting, String> values, ModuleSetting key) {
        try {
            int value = Integer.parseInt(required(values, key));
            if (value > 0) {
                return value;
            }
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Réglage numérique invalide : " + key, exception);
        }
        throw new IllegalArgumentException("Le réglage " + key + " doit être positif");
    }

    private static String required(Map<ModuleSetting, String> values, ModuleSetting key) {
        String value = values.get(key);
        if (value == null) {
            throw new IllegalArgumentException("Réglage manquant : " + key);
        }
        return value;
    }
}
