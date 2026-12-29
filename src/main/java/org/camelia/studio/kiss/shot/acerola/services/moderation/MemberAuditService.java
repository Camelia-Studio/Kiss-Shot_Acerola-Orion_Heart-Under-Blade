package org.camelia.studio.kiss.shot.acerola.services.moderation;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.utils.MarkdownSanitizer;
import net.dv8tion.jda.api.utils.TimeFormat;
import org.camelia.studio.kiss.shot.acerola.models.ModuleResourcePurpose;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.services.ServerLocales;
import org.camelia.studio.kiss.shot.acerola.utils.Messages;
import org.camelia.studio.kiss.shot.acerola.services.configuration.LogChannelResolver;
import org.camelia.studio.kiss.shot.acerola.services.configuration.ModuleConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Color;
import java.time.Instant;

/**
 * Journalise dans le salon de logs les changements de pseudo et d'avatar d'un membre, pour repérer
 * les usurpations d'identité (pseudo ou avatar copiés sur un membre important du serveur).
 */
public class MemberAuditService {
    private static final Logger logger = LoggerFactory.getLogger(MemberAuditService.class);
    private static final Color COLOR_NICKNAME = new Color(0x3498DB);
    private static final Color COLOR_AVATAR = new Color(0xE67E22);
    private static final int MAX_FIELD_LENGTH = 1024;

    public enum Kind {
        GUILD_NICKNAME(false),
        GLOBAL_NAME(false),
        USERNAME(false),
        GUILD_AVATAR(true),
        GLOBAL_AVATAR(true);

        private final boolean avatar;

        Kind(boolean avatar) {
            this.avatar = avatar;
        }

        public boolean isAvatar() {
            return avatar;
        }
    }

    public void recordNameChange(
            Guild guild,
            ModuleConfiguration configuration,
            User user,
            Kind kind,
            String oldValue,
            String newValue
    ) {
        if (kind.isAvatar()) {
            throw new IllegalArgumentException("Un changement d'avatar doit passer par recordAvatarChange");
        }
        send(guild, configuration,
                embed(ServerLocales.of(guild), guild.getMember(user), user, kind, oldValue, newValue));
    }

    public void recordAvatarChange(
            Guild guild,
            ModuleConfiguration configuration,
            User user,
            Kind kind,
            String oldAvatarUrl,
            String newAvatarUrl
    ) {
        if (!kind.isAvatar()) {
            throw new IllegalArgumentException("Un changement de pseudo doit passer par recordNameChange");
        }
        send(guild, configuration,
                embed(ServerLocales.of(guild), guild.getMember(user), user, kind, oldAvatarUrl, newAvatarUrl));
    }

    /**
     * Pour un changement de pseudo, {@code oldValue} et {@code newValue} sont les pseudos ; pour un changement
     * d'avatar, ce sont les URL des images (ou {@code null} si l'avatar par défaut est utilisé).
     */
    static MessageEmbed embed(Member member, User user, Kind kind, String oldValue, String newValue) {
        return embed(ServerLocale.FRENCH, member, user, kind, oldValue, newValue);
    }

    static MessageEmbed embed(
            ServerLocale locale, Member member, User user, Kind kind, String oldValue, String newValue) {
        EmbedBuilder embed = new EmbedBuilder()
                .setTitle(Messages.get(locale, "audit.title", Messages.get(locale, "audit.kind." + kind.name())))
                .setColor(kind.isAvatar() ? COLOR_AVATAR : COLOR_NICKNAME)
                .setTimestamp(Instant.now())
                .addField(Messages.get(locale, "audit.user"),
                        user.getAsMention() + " (" + sanitize(user.getName()) + ", " + user.getId() + ")", false);

        if (kind.isAvatar()) {
            embed.addField(Messages.get(locale, "audit.old-avatar"), imageLabel(locale, oldValue), true)
                    .addField(Messages.get(locale, "audit.new-avatar"), imageLabel(locale, newValue), true);
            if (oldValue != null) embed.setThumbnail(oldValue);
            if (newValue != null) embed.setImage(newValue);
        } else {
            embed.addField(Messages.get(locale, "audit.old-value"), textLabel(locale, oldValue), true)
                    .addField(Messages.get(locale, "audit.new-value"), textLabel(locale, newValue), true);
        }

        embed.addField(Messages.get(locale, "audit.created"),
                TimeFormat.RELATIVE.format(user.getTimeCreated()), true);
        if (member != null) {
            embed.addField(Messages.get(locale, "audit.joined"),
                    TimeFormat.RELATIVE.format(member.getTimeJoined()), true);
        }
        return embed.build();
    }

    private void send(Guild guild, ModuleConfiguration configuration, MessageEmbed embed) {
        String logChannelId = configuration.channels(ModuleResourcePurpose.LOG).stream().findFirst().orElse(null);
        LogChannelResolver.getInstance().resolve(guild, logChannelId)
                .thenAccept(logChannel -> logChannel.ifPresentOrElse(
                        channel -> channel.sendMessageEmbeds(embed).queue(
                                null,
                                error -> logger.error("Impossible d'écrire l'audit des membres dans le salon de logs", error)),
                        () -> logger.error("Salon de logs indisponible pour l'audit des membres sur {}", guild.getId())))
                .exceptionally(error -> {
                    logger.error("Impossible d'écrire l'audit des membres dans le salon de logs", error);
                    return null;
                });
    }

    private static String textLabel(ServerLocale locale, String value) {
        if (value == null || value.isBlank()) {
            return Messages.get(locale, "audit.empty");
        }
        return truncate(sanitize(value));
    }

    private static String imageLabel(ServerLocale locale, String url) {
        return url == null
                ? Messages.get(locale, "audit.default-avatar")
                : "[" + Messages.get(locale, "audit.see-image") + "](" + url + ")";
    }

    /**
     * Un pseudo ne doit pas pouvoir injecter de mise en forme dans le log, ni se faire passer pour un lien
     * cliquable ({@code [texte](url)}), que {@link MarkdownSanitizer} n'échappe pas.
     */
    private static String sanitize(String value) {
        return MarkdownSanitizer.escape(value)
                .replace("[", "\\[")
                .replace("]", "\\]");
    }

    private static String truncate(String value) {
        return value.length() <= MAX_FIELD_LENGTH ? value : value.substring(0, MAX_FIELD_LENGTH - 1) + "…";
    }
}
