package org.camelia.studio.kiss.shot.acerola.services.events;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Séries en attente de confirmation. Elles restent en mémoire : un redémarrage du bot oblige à relancer la commande.
 */
public class EventSeriesDrafts {
    // Durée de validité d'une réponse à une commande : au-delà, l'aperçu ne peut plus être mis à jour.
    static final Duration LIFETIME = Duration.ofMinutes(15);

    private static final EventSeriesDrafts INSTANCE = new EventSeriesDrafts(Clock.systemUTC());

    private final Map<String, Entry> entries = new HashMap<>();
    private final Clock clock;

    EventSeriesDrafts(Clock clock) {
        this.clock = clock;
    }

    public static EventSeriesDrafts getInstance() {
        return INSTANCE;
    }

    public synchronized String add(EventSeriesDraft draft) {
        Instant now = clock.instant();
        entries.values().removeIf(entry -> !entry.expiresAt().isAfter(now));
        String id = UUID.randomUUID().toString();
        entries.put(id, new Entry(draft, now.plus(LIFETIME)));
        return id;
    }

    /**
     * Retire la série : un double clic ne peut pas la créer deux fois.
     */
    public synchronized Optional<EventSeriesDraft> take(String id, String guildId, String authorId) {
        Entry entry = entries.get(id);
        if (entry == null
                || !entry.draft().guildId().equals(guildId)
                || !entry.draft().authorId().equals(authorId)) {
            return Optional.empty();
        }
        entries.remove(id);
        return entry.expiresAt().isAfter(clock.instant()) ? Optional.of(entry.draft()) : Optional.empty();
    }

    private record Entry(EventSeriesDraft draft, Instant expiresAt) {
    }
}
