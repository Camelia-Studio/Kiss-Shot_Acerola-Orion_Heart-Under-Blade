package org.camelia.studio.kiss.shot.acerola.services.privacy;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.utils.Messages;

import java.util.OptionalInt;

/** Contenu de {@code /privacy}. La version détaillée est sur le site. */
public final class PrivacyMessage {
    private static final String PAGE = "https://cila.camelia-studio.org/kiss-shot/guide/confidentialite";
    private static final String CONTACT = "https://discord.gg/nBuZ9vJ";

    private PrivacyMessage() {
    }

    public static MessageEmbed build(ServerLocale locale, OptionalInt retentionDays, long recordingHours) {
        String retention = retentionDays.isPresent()
                ? Messages.get(locale, "privacy.retention", retentionDays.getAsInt())
                : Messages.get(locale, "privacy.retention.unknown");

        return new EmbedBuilder()
                .setTitle(Messages.get(locale, "privacy.title"), PAGE)
                .addField(Messages.get(locale, "privacy.data.title"), Messages.get(locale, "privacy.data"), false)
                .addField(Messages.get(locale, "privacy.purpose.title"), Messages.get(locale, "privacy.purpose"), false)
                .addField(Messages.get(locale, "privacy.retention.title"),
                        retention + "\n" + Messages.get(locale, "privacy.recordings", recordingHours), false)
                .addField(Messages.get(locale, "privacy.deletion.title"), Messages.get(locale, "privacy.deletion"), false)
                .addField(Messages.get(locale, "privacy.contact.title"),
                        Messages.get(locale, "privacy.contact", CONTACT, PAGE), false)
                .build();
    }
}
