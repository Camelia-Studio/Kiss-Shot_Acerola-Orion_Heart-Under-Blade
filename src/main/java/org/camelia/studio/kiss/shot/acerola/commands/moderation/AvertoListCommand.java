package org.camelia.studio.kiss.shot.acerola.commands.moderation;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.camelia.studio.kiss.shot.acerola.interfaces.ISlashCommand;
import org.camelia.studio.kiss.shot.acerola.models.Averto;
import org.camelia.studio.kiss.shot.acerola.models.ModuleType;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.services.ServerLocales;
import org.camelia.studio.kiss.shot.acerola.utils.Messages;
import org.camelia.studio.kiss.shot.acerola.services.AvertoService;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.DefaultMemberPermissions;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class AvertoListCommand implements ISlashCommand {

    private static final Logger logger = LoggerFactory.getLogger(AvertoListCommand.class);

    @Override
    public String getName() {
        return "avertolist";
    }

    @Override
    public String getDescription() {
        return "Liste les avertissements d'un utilisateur";
    }

    @Override
    public DefaultMemberPermissions defaultPermissions() {
        return DefaultMemberPermissions.enabledFor(Permission.MODERATE_MEMBERS);
    }

    @Override
    public Set<Permission> requiredPermissions() {
        return Set.of(Permission.MODERATE_MEMBERS);
    }

    @Override
    public List<OptionData> getOptions() {
        return List.of(
                new OptionData(
                        OptionType.USER,
                        "utilisateur",
                        "L'utilisateur dont vous voulez voir les avertissements",
                        false));
    }

    @Override
    public Optional<ModuleType> requiredModule() {
        return Optional.of(ModuleType.WARNINGS);
    }

    @Override
    public void execute(SlashCommandInteractionEvent event) {
        event.deferReply().setEphemeral(true).queue();
        OptionMapping option = event.getOption("utilisateur");

        Member member = null;
        List<Averto> avertos = null;
        String guildId = event.getGuild().getId();
        ServerLocale locale = ServerLocales.of(event.getGuild());

        try {
            if (option != null) {
                member = option.getAsMember();
                avertos = AvertoService.getInstance().getLatestAvertosForUser(guildId, member.getId(), 10);
            } else {
                avertos = AvertoService.getInstance().getLatestAvertos(guildId, 10);
            }
        } catch (RuntimeException exception) {
            logger.error("Impossible de récupérer les avertissements du serveur {}", guildId, exception);
            event.getHook().editOriginal(Messages.get(locale, "averto.list.unavailable"))
                    .queue();
            return;
        }
        /*
         * 2 possibilités :
         * - Aucun utilisateur : On affiche les 10 derniers avertissements du serveur
         * - Un utilisateur : On affiche les avertissements de cet utilisateur
         */

        EmbedBuilder embedBuilder = new EmbedBuilder()
                .setTitle(Messages.get(locale, "averto.list.title",
                        member == null ? Messages.get(locale, "averto.list.everyone") : member.getEffectiveName()))
                .setColor(0xFF0000);

        int count = 0;

        for (Averto averto : avertos) {
            count++;
            if (count > 10) {
                break;
            }
            // Des mentions : Discord les affiche même quand le membre n'est pas en cache, ou a quitté le serveur.
            embedBuilder.addField(
                    Messages.get(locale, "averto.list.entry", averto.id()),
                    Messages.get(locale, "averto.list.user", "<@" + averto.userId() + ">") + "\n" +
                            Messages.get(locale, "averto.list.reason", averto.reason()) + "\n" +
                            Messages.get(locale, "averto.list.moderator",
                                    // « 0 » : le modérateur a anonymisé ses actions.
                                    "0".equals(averto.moderatorId())
                                            ? Messages.get(locale, "averto.list.anonymous")
                                            : "<@" + averto.moderatorId() + ">") + "\n" +
                            Messages.get(locale, "averto.list.date",
                                    "<t:" + averto.createdAt().getEpochSecond() + ":f>") + "\n" +
                            Messages.get(locale, "averto.list.proof", averto.file() != null
                                    ? averto.file() : Messages.get(locale, "averto.list.no-proof")),
                    false);
        }

        event.getHook().editOriginalEmbeds(embedBuilder.build()).queue();
    }

}
