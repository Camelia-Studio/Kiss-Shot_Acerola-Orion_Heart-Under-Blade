package org.camelia.studio.kiss.shot.acerola.commands.events;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Icon;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.ScheduledEvent;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.DefaultMemberPermissions;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import org.camelia.studio.kiss.shot.acerola.interfaces.ISlashCommand;
import org.camelia.studio.kiss.shot.acerola.models.ModuleType;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.services.ServerLocales;
import org.camelia.studio.kiss.shot.acerola.utils.LocalizedException;
import org.camelia.studio.kiss.shot.acerola.utils.Messages;
import org.camelia.studio.kiss.shot.acerola.services.configuration.ModuleConfigurationService;
import org.camelia.studio.kiss.shot.acerola.services.events.EventSeriesDraft;
import org.camelia.studio.kiss.shot.acerola.services.events.EventSeriesDrafts;
import org.camelia.studio.kiss.shot.acerola.services.events.EventSeriesMessages;
import org.camelia.studio.kiss.shot.acerola.services.events.EventSeriesPlanner;
import org.camelia.studio.kiss.shot.acerola.services.events.EventSeriesSettings;
import org.camelia.studio.kiss.shot.acerola.services.events.EventVenue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Prépare les événements Discord d'une série de séances. Rien n'est créé avant la confirmation de l'aperçu.
 */
public class SeriesCommand implements ISlashCommand {
    private static final Logger logger = LoggerFactory.getLogger(SeriesCommand.class);
    private static final int MAX_INTERVAL_DAYS = 365;
    private static final int MAX_DURATION_MINUTES = 24 * 60;
    private static final int MAX_IMAGE_BYTES = 8 * 1024 * 1024;

    @Override
    public String getName() {
        return "serie";
    }

    @Override
    public String getDescription() {
        return "Crée les événements Discord d'une série de séances";
    }

    @Override
    public List<OptionData> getOptions() {
        return List.of(
                new OptionData(OptionType.STRING, "titre", "Le nom de la série", true)
                        .setMaxLength(ScheduledEvent.MAX_NAME_LENGTH),
                new OptionData(OptionType.STRING, "seances", "Le nombre de parties de chaque séance, ex. : 5, 4, 4", true),
                new OptionData(OptionType.STRING, "debut", "La date de la première séance, ex. : 14/02 ou 14/02/2027", true),
                new OptionData(OptionType.STRING, "description", "La description des événements", false)
                        .setMaxLength(ScheduledEvent.MAX_DESCRIPTION_LENGTH),
                new OptionData(OptionType.ATTACHMENT, "image", "L'illustration des événements (PNG ou JPEG)", false),
                new OptionData(OptionType.STRING, "heure", "L'heure des séances, ex. : 21:30 (sinon celle du serveur)", false),
                new OptionData(OptionType.INTEGER, "intervalle", "Le nombre de jours entre deux séances (sinon celui du serveur)", false)
                        .setRequiredRange(1, MAX_INTERVAL_DAYS),
                new OptionData(OptionType.INTEGER, "duree", "La durée d'une séance en minutes (sinon celle du serveur)", false)
                        .setRequiredRange(1, MAX_DURATION_MINUTES),
                new OptionData(OptionType.CHANNEL, "salon", "Le salon vocal ou de conférence des séances (sinon le lieu du serveur)", false)
                        .setChannelTypes(ChannelType.VOICE, ChannelType.STAGE),
                new OptionData(OptionType.STRING, "lieu", "Un lieu en texte libre, à la place d'un salon", false)
                        .setMaxLength(ScheduledEvent.MAX_LOCATION_LENGTH));
    }

    @Override
    public Optional<ModuleType> requiredModule() {
        return Optional.of(ModuleType.EVENT_SERIES);
    }

    @Override
    public DefaultMemberPermissions defaultPermissions() {
        return DefaultMemberPermissions.enabledFor(Permission.CREATE_SCHEDULED_EVENTS);
    }

    @Override
    public Set<Permission> requiredPermissions() {
        return Set.of(Permission.CREATE_SCHEDULED_EVENTS);
    }

    @Override
    public void execute(SlashCommandInteractionEvent event) {
        Guild guild = event.getGuild();
        Member member = event.getMember();
        if (guild == null || member == null) {
            event.reply(ServerLocales.text(null, "error.guild-only")).setEphemeral(true).queue();
            return;
        }

        ServerLocale locale = ServerLocales.of(guild);
        event.deferReply(true).queue(hook -> {
            try {
                EventSeriesSettings settings = ModuleConfigurationService.getInstance()
                        .activeConfiguration(guild, ModuleType.EVENT_SERIES)
                        .map(EventSeriesSettings::from)
                        .orElseThrow(() -> new LocalizedException("series.module-inactive"));
                EventSeriesDraft draft = draft(event, guild, member, settings, locale);
                String draftId = EventSeriesDrafts.getInstance().add(draft);
                hook.editOriginalEmbeds(EventSeriesMessages.preview(locale, draft, settings))
                        .setComponents(EventSeriesMessages.confirmation(locale, draftId, draft.sessions().size()))
                        .queue();
            } catch (LocalizedException exception) {
                hook.editOriginal(exception.message(locale)).queue();
            } catch (RuntimeException exception) {
                logger.error("Aperçu d'une série impossible sur le serveur {}", guild.getId(), exception);
                hook.editOriginal(Messages.get(locale, "series.prepare-failed")).queue();
            }
        });
    }

    private static EventSeriesDraft draft(
            SlashCommandInteractionEvent event,
            Guild guild,
            Member member,
            EventSeriesSettings settings,
            ServerLocale locale
    ) {
        String title = Objects.requireNonNull(event.getOption("titre")).getAsString().strip();
        OptionMapping time = event.getOption("heure");
        Optional<GuildChannel> requestedChannel = Optional.ofNullable(
                event.getOption("salon", option -> (GuildChannel) option.getAsChannel()));

        EventVenue venue = EventVenue.choose(
                requestedChannel.map(GuildChannel::getId),
                event.getOption("lieu", "", OptionMapping::getAsString),
                settings);
        requestedChannel.ifPresent(channel -> checkAccess(channel, member, guild.getSelfMember()));

        String description = event.getOption("description", "", OptionMapping::getAsString).strip();
        List<EventSeriesPlanner.Session> sessions = EventSeriesPlanner.plan(
                new EventSeriesPlanner.Request(
                        title,
                        EventSeriesPlanner.parseParts(Objects.requireNonNull(event.getOption("seances")).getAsString()),
                        Objects.requireNonNull(event.getOption("debut")).getAsString(),
                        time == null ? settings.startTime() : EventSeriesPlanner.parseTime(time.getAsString()),
                        settings.timezone(),
                        event.getOption("intervalle", settings.intervalDays(), OptionMapping::getAsInt),
                        event.getOption(
                                "duree", settings.duration(), option -> Duration.ofMinutes(option.getAsLong())),
                        settings.partLabel(),
                        description,
                        settings.keyword()),
                Instant.now(),
                locale);

        return new EventSeriesDraft(
                guild.getId(),
                member.getId(),
                title,
                description,
                sessions,
                venue,
                Optional.ofNullable(event.getOption("image", OptionMapping::getAsAttachment))
                        .map(SeriesCommand::checkImage));
    }

    /**
     * Le bot ne doit pas permettre de programmer un événement là où l'auteur ne le pourrait pas lui-même.
     */
    private static void checkAccess(GuildChannel channel, Member member, Member self) {
        Permission[] permissions = EventSeriesSettings.venuePermissions(channel.getType());
        if (!member.hasPermission(channel, permissions)) {
            throw new LocalizedException("series.venue.member-permission", channel.getAsMention());
        }
        if (!self.hasPermission(channel, permissions)) {
            throw new LocalizedException("series.venue.bot-permission", channel.getAsMention());
        }
    }

    private static Message.Attachment checkImage(Message.Attachment image) {
        Icon.IconType type = image.getContentType() == null
                ? Icon.IconType.UNKNOWN
                : Icon.IconType.fromMIME(image.getContentType());
        if (type != Icon.IconType.PNG && type != Icon.IconType.JPEG) {
            throw new LocalizedException("series.image.type");
        }
        if (image.getSize() > MAX_IMAGE_BYTES) {
            throw new LocalizedException("series.image.size");
        }
        return image;
    }
}
