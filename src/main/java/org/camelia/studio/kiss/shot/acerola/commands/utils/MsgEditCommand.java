package org.camelia.studio.kiss.shot.acerola.commands.utils;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import net.dv8tion.jda.api.entities.channel.unions.GuildChannelUnion;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.DefaultMemberPermissions;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.utils.data.DataObject;
import org.camelia.studio.kiss.shot.acerola.interfaces.ISlashCommand;
import org.camelia.studio.kiss.shot.acerola.models.ModuleType;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.services.ServerLocales;
import org.camelia.studio.kiss.shot.acerola.utils.Messages;
import org.camelia.studio.kiss.shot.acerola.utils.URLFileReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

public class MsgEditCommand implements ISlashCommand {
    private static final Logger logger = LoggerFactory.getLogger(MsgEditCommand.class);

    @Override
    public String getName() {
        return "msgedit";
    }

    @Override
    public String getDescription() {
        return "Permet de modifier un message envoyé par le bot";
    }

    @Override
    public List<OptionData> getOptions() {
        return List.of(
                new OptionData(OptionType.STRING, "message_id", "L'id du message à modifier", true),
                new OptionData(OptionType.CHANNEL, "channel", "Le salon qui contient le message", true)
                        .setChannelTypes(
                                ChannelType.NEWS,
                                ChannelType.TEXT,
                                ChannelType.GUILD_NEWS_THREAD,
                                ChannelType.GUILD_PRIVATE_THREAD,
                                ChannelType.GUILD_PUBLIC_THREAD,
                                ChannelType.VOICE,
                                ChannelType.STAGE),
                new OptionData(OptionType.STRING, "message", "Le nouveau contenu", false),
                new OptionData(OptionType.ATTACHMENT, "attachment", "Le nouvel embed", false));
    }

    @Override
    public Optional<ModuleType> requiredModule() {
        return Optional.of(ModuleType.BOT_MESSAGES);
    }

    @Override
    public DefaultMemberPermissions defaultPermissions() {
        return DefaultMemberPermissions.enabledFor(Permission.MESSAGE_MANAGE);
    }

    @Override
    public Set<Permission> requiredPermissions() {
        return Set.of(Permission.MESSAGE_MANAGE);
    }

    @Override
    public void execute(SlashCommandInteractionEvent event) {
        if (!event.isFromGuild() || event.getGuild() == null) {
            event.reply(ServerLocales.text(null, "msg.guild-only"))
                    .setEphemeral(true)
                    .queue();
            return;
        }

        ServerLocale locale = ServerLocales.of(event.getGuild());
        String messageId = Objects.requireNonNull(event.getOption("message_id")).getAsString();
        GuildChannelUnion selectedChannel = Objects.requireNonNull(event.getOption("channel")).getAsChannel();
        OptionMapping message = event.getOption("message");
        OptionMapping attachment = event.getOption("attachment");
        if (message == null && attachment == null) {
            event.reply(Messages.get(locale, "msg.edit.nothing"))
                    .setEphemeral(true)
                    .queue();
            return;
        }
        if (selectedChannel.getGuild().getIdLong() != event.getGuild().getIdLong()) {
            event.reply(Messages.get(locale, "msg.wrong-server")).setEphemeral(true).queue();
            return;
        }

        GuildMessageChannel channel = selectedChannel.asGuildMessageChannel();
        if (!MsgSendCommand.hasChannelManagePermission(event.getMember(), channel)) {
            event.reply(Messages.get(locale, "msg.member-permission"))
                    .setEphemeral(true)
                    .queue();
            return;
        }
        if (!MsgSendCommand.hasBotPermissions(
                event.getGuild().getSelfMember(),
                channel,
                attachment != null,
                true)) {
            event.reply(Messages.get(locale, "msg.bot-permission"))
                    .setEphemeral(true)
                    .queue();
            return;
        }

        event.deferReply().setEphemeral(true).queue();
        try {
            MessageEmbed embed = attachment == null ? null : embedFrom(attachment);
            channel.retrieveMessageById(messageId).queue(
                    found -> editMessage(event, found, message, embed, locale),
                    error -> event.getHook().editOriginal(Messages.get(locale, "msg.not-found")).queue());
        } catch (Exception exception) {
            logger.error("Erreur lors de la modification du message", exception);
            event.getHook().editOriginal(Messages.get(locale, "msg.edit.failed", exception.getMessage()))
                    .queue();
        }
    }

    private void editMessage(
            SlashCommandInteractionEvent event,
            Message found,
            OptionMapping message,
            MessageEmbed embed,
            ServerLocale locale
    ) {
        if (!found.getAuthor().getId().equals(event.getJDA().getSelfUser().getId())) {
            event.getHook().editOriginal(Messages.get(locale, "msg.not-mine")).queue();
            return;
        }

        var action = found.editMessage(message == null ? found.getContentRaw() : message.getAsString());
        action.setEmbeds(embed == null ? found.getEmbeds() : List.of(embed));
        action.setAllowedMentions(
                MsgSendCommand.allowedMentionsFor(event.getMember(), found.getChannel().asGuildMessageChannel()));
        action.queue(
                success -> event.getHook().editOriginal(Messages.get(locale, "msg.edited")).queue(),
                error -> {
                    logger.error("Erreur lors de la modification du message", error);
                    event.getHook().editOriginal(Messages.get(locale, "msg.edit.failed", error.getMessage()))
                            .queue();
                });
    }

    private MessageEmbed embedFrom(OptionMapping attachment) throws Exception {
        Message.Attachment file = attachment.getAsAttachment();
        String content = URLFileReader.readFileFromURL(file.getUrl());
        return EmbedBuilder.fromData(DataObject.fromJson(content)).build();
    }
}
