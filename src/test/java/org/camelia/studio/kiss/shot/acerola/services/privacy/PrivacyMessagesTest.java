package org.camelia.studio.kiss.shot.acerola.services.privacy;

import net.dv8tion.jda.api.entities.MessageEmbed;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PrivacyMessagesTest {
    @ParameterizedTest
    @EnumSource(ServerLocale.class)
    void thePrivacyEmbedFitsDiscordLimits(ServerLocale locale) {
        MessageEmbed embed = PrivacyMessage.build(locale, OptionalInt.of(45), 24);

        assertTrue(embed.isSendable());
        assertTrue(embed.getFields().stream().anyMatch(field -> field.getValue().contains("45")));
        assertTrue(PrivacyMessage.build(locale, OptionalInt.empty(), 24).isSendable());
        assertTrue(DataDeletionMessages.modal(locale).getTitle().length() <= 45);
    }

    @Test
    void onlyTheExpectedWordConfirmsADeletion() {
        assertTrue(DataDeletionMessages.confirmed(" supprimer "));
        assertTrue(DataDeletionMessages.confirmed("DELETE"));
        assertFalse(DataDeletionMessages.confirmed("oui"));
        assertFalse(DataDeletionMessages.confirmed(null));
    }
}
