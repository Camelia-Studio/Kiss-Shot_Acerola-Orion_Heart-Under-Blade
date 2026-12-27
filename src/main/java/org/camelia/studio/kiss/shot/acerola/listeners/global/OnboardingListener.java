package org.camelia.studio.kiss.shot.acerola.listeners.global;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.InteractionHook;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.services.DiscordServerService;
import org.camelia.studio.kiss.shot.acerola.services.configuration.ModuleConfigurationService;
import org.camelia.studio.kiss.shot.acerola.services.onboarding.BackofficeLink;
import org.camelia.studio.kiss.shot.acerola.services.onboarding.OnboardingMessages;
import org.camelia.studio.kiss.shot.acerola.utils.Messages;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Boutons du message d'accueil et de {@code /onboarding}.
 */
public class OnboardingListener extends ListenerAdapter {
    private static final Logger logger = LoggerFactory.getLogger(OnboardingListener.class);

    @Override
    public void onButtonInteraction(@NotNull ButtonInteractionEvent event) {
        String id = event.getComponentId();
        if (!id.startsWith(OnboardingMessages.ACTION_PREFIX)) {
            return;
        }

        ServerLocale userLocale = ServerLocale.fromDiscord(event.getUserLocale());
        Guild guild = event.getGuild();
        Member member = event.getMember();
        if (guild == null || member == null) {
            event.reply(Messages.get(userLocale, "error.guild-only")).setEphemeral(true).queue();
            return;
        }
        // Le message d'accueil est public : ses boutons sont visibles de tous.
        if (!member.hasPermission(Permission.MANAGE_SERVER)) {
            event.reply(Messages.get(userLocale, "error.permission")).setEphemeral(true).queue();
            return;
        }

        if (id.startsWith(OnboardingMessages.LOCALE_PREFIX)) {
            ServerLocale locale = ServerLocale.fromCode(id.substring(OnboardingMessages.LOCALE_PREFIX.length()));
            event.deferEdit().queue(hook -> guarded(
                    hook, guild, userLocale, () -> changeLocale(hook, guild, member, locale)));
            return;
        }
        switch (id) {
            // Réponse à part et éphémère : la confirmation ne doit pas remplacer le message d'accueil.
            case OnboardingMessages.RESET -> event.deferReply(true).queue(hook -> guarded(
                    hook, guild, userLocale, () -> askResetConfirmation(hook, guild)));
            case OnboardingMessages.CONFIRM_RESET -> event.deferEdit().queue(hook -> guarded(
                    hook, guild, userLocale, () -> reset(hook, guild, member)));
            case OnboardingMessages.CANCEL_RESET -> event.deferEdit().queue(hook -> guarded(
                    hook, guild, userLocale, () -> replace(hook, currentLocale(guild), "reset.cancelled")));
            default -> logger.warn("Action d'onboarding inconnue : {}", id);
        }
    }

    private void changeLocale(InteractionHook hook, Guild guild, Member member, ServerLocale locale) {
        DiscordServerService.getInstance().changeLocale(guild.getId(), locale, member.getId());
        OnboardingMessages.View view = OnboardingMessages.dashboard(
                locale,
                guild.getSelfMember()::hasPermission,
                BackofficeLink.forServer(guild.getId()));
        hook.editOriginalEmbeds(view.embed()).setComponents(view.components()).queue();
    }

    private void askResetConfirmation(InteractionHook hook, Guild guild) {
        ServerLocale locale = currentLocale(guild);
        hook.editOriginal(Messages.get(locale, "reset.confirm"))
                .setComponents(OnboardingMessages.resetConfirmation(locale))
                .queue();
    }

    private void reset(InteractionHook hook, Guild guild, Member member) {
        ServerLocale locale;
        try {
            locale = ServerLocale.fromCode(
                    DiscordServerService.getInstance().reset(guild.getId(), member.getId()).locale());
        } finally {
            // Même sans réponse, l'API a pu effacer la configuration : ne pas garder l'ancienne en mémoire.
            ModuleConfigurationService.getInstance().evictGuild(guild.getId());
        }
        logger.info("Configuration du serveur {} effacée par {}", guild.getId(), member.getId());
        replace(hook, locale, "reset.done");
    }

    private ServerLocale currentLocale(Guild guild) {
        return ServerLocale.fromCode(DiscordServerService.getInstance().register(guild.getId()).locale());
    }

    private void replace(InteractionHook hook, ServerLocale locale, String key) {
        hook.editOriginal(Messages.get(locale, key)).setComponents().queue();
    }

    private void guarded(InteractionHook hook, Guild guild, ServerLocale userLocale, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException exception) {
            logger.error("Onboarding indisponible pour le serveur {}", guild.getId(), exception);
            hook.sendMessage(Messages.get(userLocale, "error.unavailable")).setEphemeral(true).queue();
        }
    }
}
