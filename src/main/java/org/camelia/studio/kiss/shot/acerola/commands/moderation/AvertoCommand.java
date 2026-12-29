package org.camelia.studio.kiss.shot.acerola.commands.moderation;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.camelia.studio.kiss.shot.acerola.interfaces.ISlashCommand;
import org.camelia.studio.kiss.shot.acerola.models.DiscordServer;
import org.camelia.studio.kiss.shot.acerola.models.ModuleType;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.services.ServerLocales;
import org.camelia.studio.kiss.shot.acerola.utils.Messages;
import org.camelia.studio.kiss.shot.acerola.services.AvertoService;
import org.camelia.studio.kiss.shot.acerola.services.DiscordServerService;
import org.camelia.studio.kiss.shot.acerola.services.configuration.LogChannelResolver;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.Message.Attachment;
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.DefaultMemberPermissions;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.utils.FileUpload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class AvertoCommand implements ISlashCommand {

    private static final Logger logger = LoggerFactory.getLogger(AvertoCommand.class);

    @Override
    public String getName() {
        return "averto";
    }

    @Override
    public String getDescription() {
        return "Permet d'avertir un utilisateur";
    }

    @Override
    public List<OptionData> getOptions() {
        return List.of(
                new OptionData(OptionType.USER, "utilisateur", "L'utilisateur à avertir", true),
                new OptionData(OptionType.STRING, "raison", "La raison de l'avertissement", false),
                new OptionData(OptionType.ATTACHMENT, "file", "Une preuve de l'avertissement", false));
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
    public Optional<ModuleType> requiredModule() {
        return Optional.of(ModuleType.WARNINGS);
    }

    @Override
    public void execute(SlashCommandInteractionEvent event) {
        event.deferReply().setEphemeral(true).queue();
        ServerLocale locale = ServerLocales.of(event.getGuild());
        try {
            Member moderator = event.getMember();
            Member member = event.getOption("utilisateur").getAsMember();

            OptionMapping raisonOptionMapping = event.getOption("raison");
            String reason = raisonOptionMapping == null
                    ? Messages.get(locale, "averto.no-reason")
                    : raisonOptionMapping.getAsString();

            OptionMapping fileOptionMapping = event.getOption("file");
            Attachment file = null;
            String fileUrl = null;
            String proofNotice = "";
            String guildId = event.getGuild().getId();
            DiscordServer server = DiscordServerService.getInstance().register(guildId);
            GuildMessageChannel logChannel = Optional.ofNullable(server.logChannelId())
                    .flatMap(channelId -> LogChannelResolver.getInstance().resolveNow(event.getGuild(), channelId))
                    .orElse(null);

            if (fileOptionMapping != null) {
                file = fileOptionMapping.getAsAttachment();
            }

            if (logChannel != null) {
                File fileTemp = null;
                try {
                    if (file != null) {
                        fileTemp = File.createTempFile("proof_" + member.getId() + "_", "." + file.getFileExtension());
                        fileTemp = file.getProxy().downloadToFile(fileTemp).get();
                    }

                    Message message = this.sendLogMessage(locale, logChannel, member, fileTemp, reason);

                    if (fileTemp != null && !message.getAttachments().isEmpty()) {
                        fileUrl = message.getAttachments().getFirst().getUrl();
                    }
                } catch (Exception logError) {
                    proofNotice = " " + Messages.get(locale, "averto.log-unavailable");
                    logger.warn("Impossible de journaliser l'avertissement sur {}", guildId, logError);
                } finally {
                    if (fileTemp != null) {
                        Files.deleteIfExists(fileTemp.toPath());
                    }
                }
            } else if (file != null) {
                proofNotice = " " + Messages.get(locale, "averto.no-log-channel");
            }

            AvertoService.getInstance().save(guildId, member.getId(), moderator.getId(), reason, fileUrl);

            // On tente d'envoyer un message privé à l'utilisateur averti
            member.getUser().openPrivateChannel().queue(privateChannel -> {
                privateChannel
                        .sendMessage(Messages.get(locale, "averto.dm", event.getGuild().getName(), reason))
                        .queue(null, err -> logger.warn("Impossible d'envoyer le MP d'averto : {}", err.getMessage()));
            }, err -> logger.warn("Impossible d'ouvrir le canal privé pour l'averto : {}", err.getMessage()));

            event.getHook().editOriginal(Messages.get(locale, "averto.done", member.getAsMention()) + proofNotice)
                    .queue();
        } catch (Exception e) {
            event.getHook().editOriginal(Messages.get(locale, "averto.failed", e.getMessage())).queue();
        }
    }

    private Message sendLogMessage(
            ServerLocale locale, GuildMessageChannel logChannel, Member member, File fileTemp, String reason) {
        EmbedBuilder embedBuilder = new EmbedBuilder();
        embedBuilder.setTitle(Messages.get(locale, "averto.log.title"));
        embedBuilder.setDescription(Messages.get(locale, "averto.log.description"));
        embedBuilder.addField(Messages.get(locale, "averto.field.user"), member.getAsMention(), false);
        embedBuilder.addField(Messages.get(locale, "averto.field.reason"), reason, false);

        Message msg = logChannel.sendMessageEmbeds(embedBuilder.build()).complete();

        if (fileTemp != null) {
            msg = logChannel
                    .sendFiles(FileUpload.fromData(fileTemp)).complete();
        }

        return msg;
    }
}
