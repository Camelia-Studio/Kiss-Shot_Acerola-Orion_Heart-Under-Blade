package org.camelia.studio.kiss.shot.acerola.commands.utils;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import org.camelia.studio.kiss.shot.acerola.interfaces.ISlashCommand;
import org.camelia.studio.kiss.shot.acerola.managers.CommandManager;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.services.ServerLocales;
import org.camelia.studio.kiss.shot.acerola.services.configuration.ModuleConfigurationService;
import org.camelia.studio.kiss.shot.acerola.services.help.HelpMessage;

/**
 * Liste les commandes que le membre peut utiliser maintenant sur ce serveur.
 */
public class HelpCommand implements ISlashCommand {
    @Override
    public String getName() {
        return "help";
    }

    @Override
    public String getDescription() {
        return "Liste les commandes disponibles sur ce serveur";
    }

    @Override
    public void execute(SlashCommandInteractionEvent event) {
        Guild guild = event.getGuild();
        Member member = event.getMember();
        if (guild == null || member == null) {
            event.reply(ServerLocales.text(null, "error.guild-only")).setEphemeral(true).queue();
            return;
        }

        event.deferReply(true).queue(hook -> {
            ServerLocale locale = ServerLocales.of(guild);
            hook.editOriginalEmbeds(HelpMessage.build(
                    locale,
                    new CommandManager().commands(),
                    member,
                    module -> ModuleConfigurationService.getInstance().checkAccess(guild, module).allowed()
            )).queue();
        });
    }
}
