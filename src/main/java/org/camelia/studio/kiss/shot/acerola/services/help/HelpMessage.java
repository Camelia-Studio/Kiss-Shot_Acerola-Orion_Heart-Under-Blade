package org.camelia.studio.kiss.shot.acerola.services.help;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.MessageEmbed;
import org.camelia.studio.kiss.shot.acerola.interfaces.ISlashCommand;
import org.camelia.studio.kiss.shot.acerola.models.ModuleType;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.utils.Messages;

import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Collectors;

public final class HelpMessage {
    private HelpMessage() {
    }

    /**
     * Ne montre que les commandes dont le module est actif et que les permissions du membre autorisent. Les accès
     * ajustés dans les paramètres « Intégrations » de Discord ne sont pas lisibles par le bot.
     */
    public static MessageEmbed build(
            ServerLocale locale,
            List<ISlashCommand> commands,
            Member member,
            Predicate<ModuleType> moduleActive) {
        String lines = commands.stream()
                .filter(command -> permitted(command, member))
                .filter(command -> command.requiredModule().map(moduleActive::test).orElse(true))
                .sorted(Comparator.comparing(ISlashCommand::getName))
                .map(command -> "`/" + command.getName() + "` : "
                        + Messages.get(locale, "help.command." + command.getName()))
                .collect(Collectors.joining("\n"));

        return new EmbedBuilder()
                .setTitle(Messages.get(locale, "help.title"))
                .setDescription(lines)
                .setFooter(Messages.get(locale, "help.footer"))
                .build();
    }

    private static boolean permitted(ISlashCommand command, Member member) {
        Long raw = command.defaultPermissions().getPermissionsRaw();
        if (raw != null && !member.hasPermission(Permission.getPermissions(raw))) {
            return false;
        }
        return command.requiredPermissions().isEmpty() || member.hasPermission(command.requiredPermissions());
    }
}
