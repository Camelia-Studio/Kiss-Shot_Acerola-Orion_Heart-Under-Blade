package org.camelia.studio.kiss.shot.acerola.models;

import net.dv8tion.jda.api.interactions.DiscordLocale;

import java.util.Arrays;

/**
 * Langues dans lesquelles le bot peut s'adresser à un serveur. Le français sert de repli.
 */
public enum ServerLocale {
    FRENCH("fr"),
    ENGLISH("en");

    private final String code;

    ServerLocale(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }

    public static ServerLocale fromCode(String code) {
        return Arrays.stream(values())
                .filter(locale -> locale.code.equals(code))
                .findFirst()
                .orElse(FRENCH);
    }

    public static ServerLocale fromDiscord(DiscordLocale locale) {
        return locale == DiscordLocale.ENGLISH_US || locale == DiscordLocale.ENGLISH_UK ? ENGLISH : FRENCH;
    }

    /**
     * Seuls les serveurs « Communauté » choisissent leur langue : Discord annonce l'anglais pour tous les autres,
     * ce qui ne dit rien de la langue parlée.
     */
    public static ServerLocale initialFor(DiscordLocale guildLocale, boolean community) {
        return community ? fromDiscord(guildLocale) : FRENCH;
    }
}
