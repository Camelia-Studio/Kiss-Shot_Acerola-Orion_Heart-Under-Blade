package org.camelia.studio.kiss.shot.acerola.utils;

import net.dv8tion.jda.api.interactions.DiscordLocale;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MessagesTest {
    @Test
    void everyLanguageHasTheSameTextsAndParameters() {
        var french = Messages.bundle(ServerLocale.FRENCH);
        var english = Messages.bundle(ServerLocale.ENGLISH);

        assertEquals(french.keySet(), english.keySet());
        french.keySet().forEach(key -> assertEquals(
                parameters(french.getString(key)),
                parameters(english.getString(key)),
                key));
    }

    @Test
    void theInitialLanguageFollowsCommunityServersOnly() {
        assertEquals(ServerLocale.ENGLISH, ServerLocale.initialFor(DiscordLocale.ENGLISH_US, true));
        assertEquals(ServerLocale.FRENCH, ServerLocale.initialFor(DiscordLocale.FRENCH, true));
        assertEquals(ServerLocale.FRENCH, ServerLocale.initialFor(DiscordLocale.GERMAN, true));
        // Valeur par défaut de Discord, pas un choix du serveur.
        assertEquals(ServerLocale.FRENCH, ServerLocale.initialFor(DiscordLocale.ENGLISH_US, false));
    }

    private static int parameters(String text) {
        return text.split("%s", -1).length - 1;
    }
}
