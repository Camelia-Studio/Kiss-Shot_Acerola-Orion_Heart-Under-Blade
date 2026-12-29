package org.camelia.studio.kiss.shot.acerola.managers;


import org.camelia.studio.kiss.shot.acerola.KissShotAcerola;
import org.camelia.studio.kiss.shot.acerola.interfaces.ISlashCommand;
import org.camelia.studio.kiss.shot.acerola.services.configuration.ModuleAccessResult;
import org.camelia.studio.kiss.shot.acerola.services.configuration.ModuleConfigurationService;
import org.camelia.studio.kiss.shot.acerola.utils.ReflectionUtils;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.DiscordLocale;
import net.dv8tion.jda.api.interactions.InteractionContextType;
import net.dv8tion.jda.api.interactions.commands.localization.LocalizationFunction;
import net.dv8tion.jda.api.interactions.commands.localization.ResourceBundleLocalizationFunction;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.services.ServerLocales;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;
import java.util.List;

public class CommandManager {
    private final List<ISlashCommand> slashCommands;
    private final Logger logger = LoggerFactory.getLogger(CommandManager.class);

    public CommandManager() {
        slashCommands = ReflectionUtils.loadClasses(
                "org.camelia.studio.kiss.shot.acerola.commands",
                ISlashCommand.class
        );
    }

    public List<ISlashCommand> commands() {
        return List.copyOf(slashCommands);
    }

    public void registerCommands() {
        var jda = KissShotAcerola.getJda();

        jda
                .updateCommands()
                .addCommands(
                        slashCommands
                                .stream()
                                .map((cmd) -> Commands
                                        .slash(cmd.getName(), cmd.getDescription())
                                        .addOptions(cmd.getOptions())
                                        .addSubcommands(cmd.getSubcommands())
                                        .setDefaultPermissions(cmd.defaultPermissions())
                                        .setContexts(InteractionContextType.GUILD)
                                        .setLocalizationFunction(localization()))
                                .toList()
                )
                .queue(
                        commands -> {
                            logger.info("{} commandes globales enregistrées", commands.size());
                            jda.getGuilds().forEach(guild -> guild.updateCommands().queue(
                                    guildCommands -> logger.debug(
                                            "Commandes de guilde supprimées pour {}",
                                            guild.getId()),
                                    error -> logger.error(
                                            "Impossible de supprimer les commandes de guilde pour {}",
                                            guild.getId(),
                                            error)));
                        },
                        error -> logger.error("Impossible d'enregistrer les commandes globales", error));
    }

    /** Le français est écrit dans les commandes ; les autres langues viennent de {@code i18n/commands_*}. */
    static LocalizationFunction localization() {
        DiscordLocale[] translated = Arrays.stream(ServerLocale.values())
                .filter(locale -> locale != ServerLocale.FRENCH)
                .flatMap(locale -> locale.discordLocales().stream())
                .toArray(DiscordLocale[]::new);
        return ResourceBundleLocalizationFunction.fromBundles("i18n.commands", translated).build();
    }

    public void handleCommand(String commandName, SlashCommandInteractionEvent event) {

        for (ISlashCommand command : slashCommands) {
            if (command.getName().equals(commandName)) {
                if (!command.requiredPermissions().isEmpty()
                        && (event.getMember() == null
                        || !event.getMember().hasPermission(command.requiredPermissions()))) {
                    event.reply(ServerLocales.text(event.getGuild(), "error.command-permission"))
                            .setEphemeral(true)
                            .queue();
                    return;
                }
                if (command.requiredModule().isPresent()) {
                    if (event.getGuild() == null) {
                        event.reply(ServerLocales.text(null, "error.guild-only"))
                                .setEphemeral(true)
                                .queue();
                        return;
                    }
                    ModuleAccessResult access = ModuleConfigurationService.getInstance()
                            .checkAccess(event.getGuild(), command.requiredModule().get());
                    if (!access.allowed()) {
                        event.reply(access.message()).setEphemeral(true).queue();
                        return;
                    }
                }
                command.execute(event);
                return;
            }
        }
        event.reply(ServerLocales.text(event.getGuild(), "error.unknown-command")).setEphemeral(true).queue();
    }
}
