package org.camelia.studio.kiss.shot.acerola.commands.configuration;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.DefaultMemberPermissions;
import org.camelia.studio.kiss.shot.acerola.interfaces.ISlashCommand;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.services.DiscordServerService;
import org.camelia.studio.kiss.shot.acerola.services.onboarding.BackofficeLink;
import org.camelia.studio.kiss.shot.acerola.services.onboarding.OnboardingMessages;
import org.camelia.studio.kiss.shot.acerola.utils.Messages;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Set;

/**
 * Première configuration : langue, permissions du bot et accès au backoffice, où se règlent les modules.
 */
public class OnboardingCommand implements ISlashCommand {
    private static final Logger logger = LoggerFactory.getLogger(OnboardingCommand.class);

    @Override
    public String getName() {
        return "onboarding";
    }

    @Override
    public String getDescription() {
        return "Première configuration du bot sur ce serveur";
    }

    @Override
    public DefaultMemberPermissions defaultPermissions() {
        return DefaultMemberPermissions.enabledFor(Permission.MANAGE_SERVER);
    }

    @Override
    public Set<Permission> requiredPermissions() {
        return Set.of(Permission.MANAGE_SERVER);
    }

    @Override
    public void execute(SlashCommandInteractionEvent event) {
        ServerLocale userLocale = ServerLocale.fromDiscord(event.getUserLocale());
        Guild guild = event.getGuild();
        if (guild == null) {
            event.reply(Messages.get(userLocale, "error.guild-only")).setEphemeral(true).queue();
            return;
        }

        event.deferReply(true).queue(hook -> {
            try {
                // L'enregistrement est idempotent et rattrape un serveur que l'API n'aurait pas reçu à l'arrivée.
                ServerLocale locale = ServerLocale.fromCode(
                        DiscordServerService.getInstance().register(guild.getId()).locale());
                OnboardingMessages.View view = OnboardingMessages.dashboard(
                        locale,
                        guild.getSelfMember()::hasPermission,
                        BackofficeLink.forServer(guild.getId()));
                hook.editOriginalEmbeds(view.embed()).setComponents(view.components()).queue();
            } catch (RuntimeException exception) {
                logger.error("Onboarding indisponible pour le serveur {}", guild.getId(), exception);
                hook.editOriginal(Messages.get(userLocale, "error.unavailable")).queue();
            }
        });
    }
}
