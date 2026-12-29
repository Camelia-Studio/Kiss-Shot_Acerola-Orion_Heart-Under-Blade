package org.camelia.studio.kiss.shot.acerola.models;

import net.dv8tion.jda.api.interactions.DiscordLocale;

import java.util.Arrays;
import java.util.List;

/**
 * Langues dans lesquelles le bot peut s'adresser à un serveur. Le français sert de repli.
 */
public enum ServerLocale {
    FRENCH("fr", DiscordLocale.FRENCH),
    ENGLISH("en", DiscordLocale.ENGLISH_US, DiscordLocale.ENGLISH_UK);

    private final String code;
    private final List<DiscordLocale> discordLocales;

    ServerLocale(String code, DiscordLocale... discordLocales) {
        this.code = code;
        this.discordLocales = List.of(discordLocales);
    }

    public List<DiscordLocale> discordLocales() {
        return discordLocales;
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
        return Arrays.stream(values())
                .filter(value -> value.discordLocales.contains(locale))
                .findFirst()
                .orElse(FRENCH);
    }

    /**
     * Seuls les serveurs « Communauté » choisissent leur langue : Discord annonce l'anglais pour tous les autres,
     * ce qui ne dit rien de la langue parlée.
     */
    public static ServerLocale initialFor(DiscordLocale guildLocale, boolean community) {
        return community ? fromDiscord(guildLocale) : FRENCH;
    }
}
