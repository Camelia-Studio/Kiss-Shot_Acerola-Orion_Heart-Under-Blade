package org.camelia.studio.kiss.shot.acerola.utils;

import net.dv8tion.jda.api.interactions.DiscordLocale;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MessagesTest {
    @Test
    void everyLanguageHasTheSameTextsAndParameters() {
        var french = Messages.bundle(ServerLocale.FRENCH);

        for (ServerLocale locale : ServerLocale.values()) {
            var translated = Messages.bundle(locale);
            assertEquals(french.keySet(), translated.keySet(), locale.code());
            french.keySet().forEach(key -> assertEquals(
                    parameters(french.getString(key)),
                    parameters(translated.getString(key)),
                    locale.code() + " " + key));
        }
    }

    @Test
    void theInitialLanguageFollowsCommunityServersOnly() {
        assertEquals(ServerLocale.ENGLISH, ServerLocale.initialFor(DiscordLocale.ENGLISH_US, true));
        assertEquals(ServerLocale.FRENCH, ServerLocale.initialFor(DiscordLocale.FRENCH, true));
        assertEquals(ServerLocale.FRENCH, ServerLocale.initialFor(DiscordLocale.GERMAN, true));
        // Valeur par défaut de Discord, pas un choix du serveur.
        assertEquals(ServerLocale.FRENCH, ServerLocale.initialFor(DiscordLocale.ENGLISH_US, false));
    }

    private static List<String> parameters(String text) {
        return Pattern.compile("%[sd%]").matcher(text).results().map(MatchResult::group).toList();
    }
}
