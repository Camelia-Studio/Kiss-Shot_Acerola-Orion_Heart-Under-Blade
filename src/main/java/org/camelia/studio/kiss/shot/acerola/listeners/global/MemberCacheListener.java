package org.camelia.studio.kiss.shot.acerola.listeners.global;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.events.guild.GuildLeaveEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.camelia.studio.kiss.shot.acerola.KissShotAcerola;
import org.camelia.studio.kiss.shot.acerola.services.moderation.MemberCacheRegistry;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Vérifie régulièrement quels serveurs ont besoin de tous leurs membres : un module peut être activé depuis le
 * backoffice, sans que le bot reçoive d'événement.
 */
public class MemberCacheListener extends ListenerAdapter {
    private static final Logger logger = LoggerFactory.getLogger(MemberCacheListener.class);
    private static final long PERIOD_SECONDS = 120;

    public MemberCacheListener() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "member-cache-refresh");
            thread.setDaemon(true);
            return thread;
        });
        // Les listeners sont ajoutés après la connexion : le premier passage couvre les serveurs déjà prêts.
        scheduler.scheduleWithFixedDelay(this::refreshAll, 0, PERIOD_SECONDS, TimeUnit.SECONDS);
    }

    @Override
    public void onGuildLeave(@NotNull GuildLeaveEvent event) {
        MemberCacheRegistry.forget(event.getGuild().getId());
    }

    private void refreshAll() {
        JDA jda = KissShotAcerola.getJda();
        if (jda == null) {
            return;
        }
        jda.getGuilds().forEach(guild -> {
            try {
                MemberCacheRegistry.refresh(guild);
            } catch (RuntimeException exception) {
                // Une exception arrêterait les passages suivants.
                logger.warn("Cache des membres non actualisé pour le serveur {}", guild.getId(), exception);
            }
        });
    }
}
