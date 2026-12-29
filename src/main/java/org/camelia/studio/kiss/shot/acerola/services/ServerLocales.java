package org.camelia.studio.kiss.shot.acerola.services;

import net.dv8tion.jda.api.entities.Guild;
import org.camelia.studio.kiss.shot.acerola.api.ApiClient;
import org.camelia.studio.kiss.shot.acerola.api.ServerApi;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.utils.Messages;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Langue choisie par chaque serveur, gardée en mémoire. Sans réponse de l'API, le bot garde la dernière langue
 * connue, sinon le français : une panne ne doit pas empêcher de répondre.
 */
public final class ServerLocales {
    private static final Logger logger = LoggerFactory.getLogger(ServerLocales.class);
    private static final Duration TTL = Duration.ofSeconds(30);
    private static final Map<String, Entry> CACHE = new ConcurrentHashMap<>();

    private ServerLocales() {
    }

    public static ServerLocale of(Guild guild) {
        if (guild == null) {
            return ServerLocale.FRENCH;
        }
        Entry entry = CACHE.get(guild.getId());
        if (entry != null && Instant.now().isBefore(entry.expiresAt())) {
            return entry.locale();
        }
        ServerLocale locale;
        try {
            locale = new ServerApi(ApiClient.getInstance()).findLocale(guild.getId())
                    .orElse(ServerLocale.FRENCH);
        } catch (RuntimeException exception) {
            logger.warn("Langue du serveur {} indisponible", guild.getId(), exception);
            locale = entry == null ? ServerLocale.FRENCH : entry.locale();
        }
        remember(guild.getId(), locale);
        return locale;
    }

    public static void remember(String guildId, ServerLocale locale) {
        CACHE.put(guildId, new Entry(locale, Instant.now().plus(TTL)));
    }

    public static void forget(String guildId) {
        CACHE.remove(guildId);
    }

    /** Texte dans la langue du serveur. */
    public static String text(Guild guild, String key, Object... arguments) {
        return Messages.get(of(guild), key, arguments);
    }

    private record Entry(ServerLocale locale, Instant expiresAt) {
    }
}
