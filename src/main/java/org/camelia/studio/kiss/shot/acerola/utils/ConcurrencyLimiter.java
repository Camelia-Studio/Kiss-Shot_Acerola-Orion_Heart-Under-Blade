package org.camelia.studio.kiss.shot.acerola.utils;

import java.util.HashMap;
import java.util.Map;

/**
 * Nombre de traitements simultanés, au total et par serveur. Un traitement en trop est refusé, pas mis en attente :
 * une file grossirait sans limite.
 */
public final class ConcurrencyLimiter {
    private final int total;
    private final int perServer;
    private final Map<String, Integer> running = new HashMap<>();
    private int count;

    public ConcurrencyLimiter(int total, int perServer) {
        this.total = total;
        this.perServer = perServer;
    }

    /** Chaque accord doit être rendu par {@link #release}. */
    public synchronized boolean tryAcquire(String guildId) {
        if (count >= total || running.getOrDefault(guildId, 0) >= perServer) {
            return false;
        }
        count++;
        running.merge(guildId, 1, Integer::sum);
        return true;
    }

    public synchronized void release(String guildId) {
        count--;
        running.computeIfPresent(guildId, (id, value) -> value > 1 ? value - 1 : null);
    }
}
