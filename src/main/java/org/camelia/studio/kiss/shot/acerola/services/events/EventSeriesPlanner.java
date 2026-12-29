package org.camelia.studio.kiss.shot.acerola.services.events;

import net.dv8tion.jda.api.entities.ScheduledEvent;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.utils.LocalizedException;
import org.camelia.studio.kiss.shot.acerola.utils.Messages;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Calcule les séances d'une série. Une saisie inexploitable lève une {@link IllegalArgumentException}
 * dont le message est destiné à l'auteur de la commande.
 */
public final class EventSeriesPlanner {
    // Au-delà, l'aperçu et l'annonce ne tiendraient plus dans un embed.
    public static final int MAX_SESSIONS = 25;
    private static final int MAX_PARTS_PER_SESSION = 999;
    // Limite de Discord : une date plus lointaine est refusée.
    private static final int MAX_YEARS_AHEAD = 5;
    // Un 29 février peut se faire attendre huit ans (2096 à 2104).
    private static final int MAX_YEARS_TO_NEXT_DATE = 8;

    private static final Pattern DATE = Pattern.compile("(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}))?");
    private static final Pattern TIME = Pattern.compile("(\\d{1,2})(?:[:hH](\\d{2})?)?");

    private EventSeriesPlanner() {
    }

    public static List<Session> plan(Request request, Instant now) {
        return plan(request, now, ServerLocale.FRENCH);
    }

    /**
     * @param locale langue du serveur, pour les noms d'événements visibles par ses membres
     */
    public static List<Session> plan(Request request, Instant now, ServerLocale locale) {
        String title = request.title().strip();
        if (title.isEmpty()) {
            throw new LocalizedException("series.title.empty");
        }
        String description = description(request.description(), request.keyword());
        int total = request.parts().stream().mapToInt(Integer::intValue).sum();
        int digits = Math.max(2, String.valueOf(total).length());
        ZonedDateTime firstStart = firstStart(request, now);

        List<Session> sessions = new ArrayList<>();
        int firstPart = 1;
        for (int index = 0; index < request.parts().size(); index++) {
            int lastPart = firstPart + request.parts().get(index) - 1;
            String parts = partsLabel(locale, request.partLabel(), firstPart, lastPart, digits);
            String name = title + " | " + parts;
            if (name.length() > ScheduledEvent.MAX_NAME_LENGTH) {
                throw new LocalizedException("series.title.too-long", name, ScheduledEvent.MAX_NAME_LENGTH);
            }
            // Ajouter des jours dans le fuseau garde la même heure locale malgré les changements d'heure.
            ZonedDateTime start = firstStart.plusDays((long) index * request.intervalDays());
            sessions.add(new Session(
                    name,
                    parts,
                    description,
                    start.toInstant(),
                    start.toInstant().plus(request.duration())));
            firstPart = lastPart + 1;
        }

        if (sessions.getLast().end().isAfter(now.atZone(request.timezone()).plusYears(MAX_YEARS_AHEAD).toInstant())) {
            throw new LocalizedException("series.date.too-far", MAX_YEARS_AHEAD);
        }
        return List.copyOf(sessions);
    }

    /**
     * « 5, 4, 4 » : trois séances de 5, 4 et 4 parties.
     */
    public static List<Integer> parseParts(String input) {
        List<Integer> parts = new ArrayList<>();
        for (String value : input.strip().split("\\s*[,;+]\\s*|\\s+")) {
            if (!value.matches("\\d{1,3}") || Integer.parseInt(value) == 0) {
                throw new LocalizedException("series.parts.invalid", MAX_PARTS_PER_SESSION);
            }
            parts.add(Integer.parseInt(value));
        }
        if (parts.size() > MAX_SESSIONS) {
            throw new LocalizedException("series.parts.too-many", MAX_SESSIONS);
        }
        return List.copyOf(parts);
    }

    /**
     * Accepte « 21:30 », « 21h30 », « 21h » et « 21 ».
     */
    public static LocalTime parseTime(String input) {
        Matcher matcher = TIME.matcher(input.strip());
        if (matcher.matches()) {
            try {
                return LocalTime.of(
                        Integer.parseInt(matcher.group(1)),
                        matcher.group(2) == null ? 0 : Integer.parseInt(matcher.group(2)));
            } catch (DateTimeException exception) {
                // Heure impossible : même message que pour un format inconnu.
            }
        }
        throw new LocalizedException("series.time.invalid");
    }

    private static ZonedDateTime firstStart(Request request, Instant now) {
        Matcher matcher = DATE.matcher(request.firstDate().strip());
        if (!matcher.matches()) {
            throw invalidDate();
        }
        int day = Integer.parseInt(matcher.group(1));
        int month = Integer.parseInt(matcher.group(2));

        if (matcher.group(3) != null) {
            ZonedDateTime start = startOn(Integer.parseInt(matcher.group(3)), month, day, request);
            if (start == null) {
                throw invalidDate();
            }
            if (!start.toInstant().isAfter(now)) {
                throw new LocalizedException("series.date.past");
            }
            return start;
        }

        int currentYear = now.atZone(request.timezone()).getYear();
        for (int year = currentYear; year <= currentYear + MAX_YEARS_TO_NEXT_DATE; year++) {
            ZonedDateTime start = startOn(year, month, day, request);
            if (start != null && start.toInstant().isAfter(now)) {
                return start;
            }
        }
        throw invalidDate();
    }

    private static ZonedDateTime startOn(int year, int month, int day, Request request) {
        try {
            return ZonedDateTime.of(LocalDate.of(year, month, day), request.startTime(), request.timezone());
        } catch (DateTimeException exception) {
            return null;
        }
    }

    private static IllegalArgumentException invalidDate() {
        return new LocalizedException("series.date.invalid");
    }

    private static String partsLabel(ServerLocale locale, String label, int first, int last, int digits) {
        String format = "%0" + digits + "d";
        String numbers = first == last
                ? format.formatted(first)
                : Messages.get(locale, "series.parts.range", format.formatted(first), format.formatted(last));
        return label.isBlank() ? numbers : label + " " + numbers;
    }

    private static String description(String description, String keyword) {
        String text = description.strip();
        if (!keyword.isBlank()) {
            text = text.isEmpty() ? keyword : text + "\n\n" + keyword;
        }
        if (text.length() > ScheduledEvent.MAX_DESCRIPTION_LENGTH) {
            throw new LocalizedException(
                    "series.description.too-long", text.length(), ScheduledEvent.MAX_DESCRIPTION_LENGTH);
        }
        return text;
    }

    /**
     * @param parts     nombre de parties de chaque séance
     * @param firstDate date saisie par l'auteur de la commande
     */
    public record Request(
            String title,
            List<Integer> parts,
            String firstDate,
            LocalTime startTime,
            ZoneId timezone,
            int intervalDays,
            Duration duration,
            String partLabel,
            String description,
            String keyword
    ) {
        public Request {
            parts = List.copyOf(parts);
        }
    }

    /**
     * @param parts parties couvertes, telles qu'affichées (« Ép. 01 à 05 »)
     */
    public record Session(String name, String parts, String description, Instant start, Instant end) {
    }
}
