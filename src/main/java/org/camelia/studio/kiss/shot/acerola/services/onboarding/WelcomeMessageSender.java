package org.camelia.studio.kiss.shot.acerola.services.onboarding;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import org.camelia.studio.kiss.shot.acerola.models.ServerArrival;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Accueil d'un serveur : salon système, sinon premier salon accessible, sinon message privé au propriétaire.
 * Si tout échoue, {@code /onboarding} reste disponible.
 */
public class WelcomeMessageSender {
    private static final Logger logger = LoggerFactory.getLogger(WelcomeMessageSender.class);

    public void send(Guild guild, ServerLocale locale, ServerArrival arrival) {
        Optional<String> backofficeUrl = BackofficeLink.forServer(guild.getId());
        List<TextChannel> channels = candidates(
                guild.getSystemChannel(),
                guild.getTextChannels(),
                TextChannel::canTalk);

        sendToFirst(
                channels,
                OnboardingMessages.welcome(locale, arrival, backofficeUrl),
                () -> sendToOwner(
                        guild,
                        OnboardingMessages.ownerWelcome(locale, arrival, guild.getName(), backofficeUrl)));
    }

    /**
     * Au plus deux salons : insister sur tous ceux d'un grand serveur n'apporterait rien.
     */
    static <T> List<T> candidates(T systemChannel, List<T> channels, Predicate<T> writable) {
        return Stream.concat(Stream.of(Optional.ofNullable(systemChannel)).flatMap(Optional::stream), channels.stream())
                .filter(Objects::nonNull)
                .distinct()
                .filter(writable)
                .limit(2)
                .toList();
    }

    private void sendToFirst(List<TextChannel> channels, MessageCreateData message, Runnable fallback) {
        if (channels.isEmpty()) {
            fallback.run();
            return;
        }
        TextChannel channel = channels.getFirst();
        channel.sendMessage(message).queue(
                sent -> logger.info("Message d'accueil envoyé sur le serveur {}", channel.getGuild().getId()),
                error -> {
                    logger.warn("Accueil impossible dans le salon {} : {}", channel.getId(), error.getMessage());
                    sendToFirst(channels.subList(1, channels.size()), message, fallback);
                });
    }

    private void sendToOwner(Guild guild, MessageCreateData message) {
        guild.retrieveOwner()
                .flatMap(owner -> owner.getUser().openPrivateChannel())
                .flatMap(channel -> channel.sendMessage(message))
                .queue(
                        sent -> logger.info("Message d'accueil du serveur {} envoyé au propriétaire", guild.getId()),
                        error -> logger.warn(
                                "Aucun message d'accueil possible pour le serveur {} : {}",
                                guild.getId(),
                                error.getMessage()));
    }
}
