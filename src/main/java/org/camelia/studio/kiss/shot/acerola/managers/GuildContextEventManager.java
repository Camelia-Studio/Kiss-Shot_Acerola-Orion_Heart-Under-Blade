package org.camelia.studio.kiss.shot.acerola.managers;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.events.GenericEvent;
import net.dv8tion.jda.api.events.guild.GenericGuildEvent;
import net.dv8tion.jda.api.events.interaction.GenericInteractionCreateEvent;
import net.dv8tion.jda.api.events.message.GenericMessageEvent;
import net.dv8tion.jda.api.hooks.InterfacedEventManager;
import org.jetbrains.annotations.NotNull;
import org.slf4j.MDC;

/**
 * Ajoute le serveur concerné aux journaux écrits pendant le traitement d'un événement.
 */
public class GuildContextEventManager extends InterfacedEventManager {
    private static final String KEY = "guild";

    @Override
    public void handle(@NotNull GenericEvent event) {
        Guild guild = guildOf(event);
        if (guild == null) {
            super.handle(event);
            return;
        }
        try (var ignored = MDC.putCloseable(KEY, guild.getId())) {
            super.handle(event);
        }
    }

    private static Guild guildOf(GenericEvent event) {
        return switch (event) {
            case GenericGuildEvent guildEvent -> guildEvent.getGuild();
            case GenericMessageEvent message when message.isFromGuild() -> message.getGuild();
            case GenericInteractionCreateEvent interaction -> interaction.getGuild();
            default -> null;
        };
    }
}
