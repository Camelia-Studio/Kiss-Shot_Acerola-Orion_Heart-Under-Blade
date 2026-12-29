package org.camelia.studio.kiss.shot.acerola.listeners.global;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.InteractionHook;
import net.dv8tion.jda.api.interactions.modals.ModalMapping;
import org.camelia.studio.kiss.shot.acerola.audio.PlayerManager;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.services.DiscordServerService;
import org.camelia.studio.kiss.shot.acerola.services.ServerLocales;
import org.camelia.studio.kiss.shot.acerola.services.configuration.ModuleConfigurationService;
import org.camelia.studio.kiss.shot.acerola.services.moderation.MemberCacheRegistry;
import org.camelia.studio.kiss.shot.acerola.services.privacy.DataDeletionMessages;
import org.camelia.studio.kiss.shot.acerola.services.recording.RecordingService;
import org.camelia.studio.kiss.shot.acerola.utils.Messages;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class DataDeletionListener extends ListenerAdapter {
    private static final Logger logger = LoggerFactory.getLogger(DataDeletionListener.class);

    @Override
    public void onButtonInteraction(@NotNull ButtonInteractionEvent event) {
        String id = event.getComponentId();
        if (!id.startsWith(DataDeletionMessages.PREFIX)) {
            return;
        }
        Guild guild = event.getGuild();
        ServerLocale locale = ServerLocales.of(guild);
        if (!allowed(guild, event.getMember())) {
            event.reply(Messages.get(locale, "error.permission")).setEphemeral(true).queue();
            return;
        }
        if (DataDeletionMessages.CONTINUE.equals(id)) {
            event.replyModal(DataDeletionMessages.modal(locale)).queue();
            return;
        }
        event.editMessage(Messages.get(locale, "delete-data.cancelled")).setComponents().queue();
    }

    @Override
    public void onModalInteraction(@NotNull ModalInteractionEvent event) {
        if (!DataDeletionMessages.MODAL.equals(event.getModalId())) {
            return;
        }
        Guild guild = event.getGuild();
        Member member = event.getMember();
        ServerLocale locale = ServerLocales.of(guild);
        if (!allowed(guild, member)) {
            event.reply(Messages.get(locale, "error.permission")).setEphemeral(true).queue();
            return;
        }
        ModalMapping answer = event.getValue(DataDeletionMessages.WORD_FIELD);
        if (answer == null || !DataDeletionMessages.confirmed(answer.getAsString())) {
            event.reply(Messages.get(locale, "delete-data.cancelled")).setEphemeral(true).queue();
            return;
        }
        event.deferReply(true).queue(hook -> erase(hook, guild, member, locale));
    }

    private void erase(InteractionHook hook, Guild guild, Member member, ServerLocale locale) {
        try {
            try {
                DiscordServerService.getInstance().erase(guild.getId(), member.getId());
            } finally {
                // Même sans réponse, l'API a pu tout effacer : ne rien garder de l'ancienne configuration.
                ModuleConfigurationService.getInstance().evictGuild(guild.getId());
                ServerLocales.forget(guild.getId());
                MemberCacheRegistry.forget(guild.getId());
                guild.pruneMemberCache();
            }
            RecordingService.cleanupGuildIfInitialized(guild);
            PlayerManager.cleanupGuildIfInitialized(guild);
            // Le bot est toujours là : sans enregistrement vierge, plus aucune commande de réglage ne répondrait.
            DiscordServerService.getInstance().join(guild.getId(), locale);
            logger.info("Données du serveur {} supprimées à la demande de {}", guild.getId(), member.getId());
            hook.sendMessage(Messages.get(locale, "delete-data.done")).setEphemeral(true).queue();
        } catch (RuntimeException exception) {
            logger.error("Suppression des données impossible pour le serveur {}", guild.getId(), exception);
            hook.sendMessage(Messages.get(locale, "delete-data.failed")).setEphemeral(true).queue();
        }
    }

    private static boolean allowed(Guild guild, Member member) {
        return guild != null && member != null && member.hasPermission(Permission.MANAGE_SERVER);
    }
}
