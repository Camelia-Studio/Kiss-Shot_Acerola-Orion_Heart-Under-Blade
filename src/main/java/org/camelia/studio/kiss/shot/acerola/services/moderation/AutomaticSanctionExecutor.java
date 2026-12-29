package org.camelia.studio.kiss.shot.acerola.services.moderation;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.requests.restaction.AuditableRestAction;
import org.camelia.studio.kiss.shot.acerola.models.ModuleResourcePurpose;
import org.camelia.studio.kiss.shot.acerola.models.SanctionAction;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.services.ServerLocales;
import org.camelia.studio.kiss.shot.acerola.utils.Messages;
import org.camelia.studio.kiss.shot.acerola.services.configuration.LogChannelResolver;
import org.camelia.studio.kiss.shot.acerola.services.configuration.ModuleConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Color;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

public class AutomaticSanctionExecutor {
    private static final Logger logger = LoggerFactory.getLogger(AutomaticSanctionExecutor.class);
    private static final Color COLOR_SUCCESS = new Color(0x6A0DAD);
    private static final Color COLOR_FAILURE = Color.ORANGE;

    public void execute(
            Member member,
            Message triggerMessage,
            ModuleConfiguration configuration,
            SanctionAction action,
            Duration timeout,
            int banHistoryDays,
            boolean deleteTriggerMessage,
            String rule,
            String details
    ) {
        if (ModerationProtectionService.isProtected(
                member,
                configuration.roles(ModuleResourcePurpose.PROTECTED))) {
            return;
        }

        ServerLocale locale = ServerLocales.of(member.getGuild());
        if (deleteTriggerMessage && triggerMessage != null) {
            deleteTrigger(locale, triggerMessage, configuration, member, rule);
        }

        if (action == SanctionAction.LOG_ONLY) {
            sendLog(locale, configuration, member, action, rule, details, null);
            return;
        }
        if (!member.getGuild().getSelfMember().canInteract(member)) {
            sendLog(
                    locale,
                    configuration,
                    member,
                    action,
                    rule,
                    details,
                    Messages.get(locale, "sanction.hierarchy"));
            return;
        }

        AuditableRestAction<Void> restAction = switch (action) {
            case TIMEOUT -> member.timeoutFor(timeout);
            case KICK -> member.kick();
            case BAN -> member.ban(banHistoryDays, TimeUnit.DAYS);
            case LOG_ONLY -> throw new IllegalStateException("Action de journalisation déjà traitée");
        };

        restAction.reason(Messages.get(locale, "sanction.audit-reason", rule)).queue(
                ignored -> {
                    logger.info("Sanction automatique {} appliquée à {} : {}", action, member.getId(), rule);
                    sendLog(locale, configuration, member, action, rule, details, null);
                },
                error -> {
                    logger.error("Échec de la sanction automatique {} pour {}", action, member.getId(), error);
                    sendLog(locale, configuration, member, action, rule, details, error.getMessage());
                });
    }

    private void deleteTrigger(
            ServerLocale locale,
            Message message,
            ModuleConfiguration configuration,
            Member member,
            String rule
    ) {
        message.delete().reason(Messages.get(locale, "sanction.delete-reason")).queue(
                ignored -> logger.debug("Message déclencheur {} supprimé", message.getId()),
                error -> {
                    logger.error("Impossible de supprimer le message déclencheur {}", message.getId(), error);
                    sendLog(
                            locale,
                            configuration,
                            member,
                            SanctionAction.LOG_ONLY,
                            rule,
                            Messages.get(locale, "sanction.delete-failed"),
                            error.getMessage());
                });
    }

    private void sendLog(
            ServerLocale locale,
            ModuleConfiguration configuration,
            Member member,
            SanctionAction action,
            String rule,
            String details,
            String errorReason
    ) {
        boolean success = errorReason == null;
        EmbedBuilder embed = new EmbedBuilder()
                .setTitle(Messages.get(locale, success ? "sanction.success" : "sanction.failure"))
                .setColor(success ? COLOR_SUCCESS : COLOR_FAILURE)
                .addField(Messages.get(locale, "sanction.user"),
                        member.getUser().getName() + " (" + member.getId() + ")", true)
                .addField(Messages.get(locale, "sanction.action"),
                        Messages.get(locale, "modal.action." + action.name()), true)
                .addField(Messages.get(locale, "sanction.rule"), rule, false)
                .addField(Messages.get(locale, "sanction.details"), details, false);
        if (!success) {
            embed.addField(Messages.get(locale, "sanction.error"), errorReason, false);
        }
        LogChannelResolver.getInstance().resolve(member.getGuild(), configuration.logChannelId())
                .thenAccept(logChannel -> logChannel.ifPresentOrElse(
                        channel -> channel.sendMessageEmbeds(embed.build()).queue(
                                null,
                                error -> logger.error("Impossible d'écrire dans le salon de logs", error)),
                        () -> logger.error(
                                "Salon de logs indisponible pour la sanction automatique sur {}",
                                member.getGuild().getId())))
                .exceptionally(error -> {
                    logger.error("Impossible d'écrire dans le salon de logs", error);
                    return null;
                });
    }
}
