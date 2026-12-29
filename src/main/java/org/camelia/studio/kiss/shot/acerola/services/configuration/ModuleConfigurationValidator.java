package org.camelia.studio.kiss.shot.acerola.services.configuration;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import org.camelia.studio.kiss.shot.acerola.models.ModuleResourcePurpose;
import org.camelia.studio.kiss.shot.acerola.models.SanctionAction;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.services.ServerLocales;
import org.camelia.studio.kiss.shot.acerola.services.events.EventSeriesSettings;
import org.camelia.studio.kiss.shot.acerola.services.moderation.ModerationSettings;
import org.camelia.studio.kiss.shot.acerola.utils.LocalizedException;

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Vérifie qu'un module peut fonctionner sur le serveur. La raison d'un refus est rédigée dans la langue du serveur :
 * elle est affichée telle quelle et enregistrée comme cause de suspension.
 */
public class ModuleConfigurationValidator {
    private final BiFunction<Guild, String, Optional<GuildMessageChannel>> logChannels;
    private final Function<Guild, ServerLocale> locales;

    public ModuleConfigurationValidator() {
        this(LogChannelResolver.getInstance()::resolveNow, ServerLocales::of);
    }

    ModuleConfigurationValidator(BiFunction<Guild, String, Optional<GuildMessageChannel>> logChannels) {
        this(logChannels, guild -> ServerLocale.FRENCH);
    }

    private ModuleConfigurationValidator(
            BiFunction<Guild, String, Optional<GuildMessageChannel>> logChannels,
            Function<Guild, ServerLocale> locales
    ) {
        this.logChannels = logChannels;
        this.locales = locales;
    }

    public ModuleValidationResult validate(Guild guild, ModuleConfiguration configuration) {
        return localized(guild, () -> check(guild, configuration));
    }

    public ModuleValidationResult validateLogChannel(Guild guild, String channelId) {
        return localized(guild, () -> checkLogChannel(guild, channelId));
    }

    private ModuleValidationResult localized(Guild guild, Supplier<ModuleValidationResult> check) {
        try {
            return check.get();
        } catch (LocalizedException exception) {
            return ModuleValidationResult.invalid(exception.message(locales.apply(guild)));
        } catch (IllegalArgumentException exception) {
            return ModuleValidationResult.invalid(exception.getMessage());
        }
    }

    private static ModuleValidationResult refuse(String key, Object... arguments) {
        throw new LocalizedException(key, arguments);
    }

    private ModuleValidationResult check(Guild guild, ModuleConfiguration configuration) {
        Member self = guild.getSelfMember();
        return switch (configuration.module()) {
            case WARNINGS -> ModuleValidationResult.success();
            case AUTO_ROLE -> validateAutoRole(guild, self, configuration);
            case MUSIC -> hasUsableVoiceChannel(guild, self, Permission.VOICE_CONNECT, Permission.VOICE_SPEAK)
                    ? ModuleValidationResult.success()
                    : refuse("validation.music-voice");
            case VOICE_RECORDING -> hasUsableVoiceChannel(guild, self, Permission.VOICE_CONNECT)
                    ? ModuleValidationResult.success()
                    : refuse("validation.recording-voice");
            case BOT_MESSAGES -> hasUsableMessageChannel(
                    guild,
                    self,
                    Permission.VIEW_CHANNEL,
                    Permission.MESSAGE_SEND,
                    Permission.MESSAGE_HISTORY)
                    ? ModuleValidationResult.success()
                    : refuse("validation.bot-messages");
            case LINK_ENRICHMENT -> hasUsableMessageChannel(
                    guild,
                    self,
                    Permission.VIEW_CHANNEL,
                    Permission.MESSAGE_SEND,
                    Permission.MESSAGE_EMBED_LINKS,
                    Permission.MESSAGE_ATTACH_FILES)
                    ? ModuleValidationResult.success()
                    : refuse("validation.link-enrichment");
            case INTEGRATION_REMOVAL -> validateWatchedChannels(guild, self, configuration, true);
            case ANTI_RAID -> validateAntiRaid(guild, self, configuration);
            case AUTO_SANCTION_CHANNEL -> validateAutomaticSanction(guild, self, configuration, true, false);
            case AUTO_SANCTION_ROLE -> validateAutomaticSanction(guild, self, configuration, false, true);
            case MEMBER_AUDIT -> validateMemberAudit(guild, configuration);
            case EVENT_SERIES -> validateEventSeries(guild, self, configuration);
        };
    }

    private ModuleValidationResult checkLogChannel(Guild guild, String channelId) {
        if (channelId == null || channelId.isBlank()) {
            return ModuleValidationResult.success();
        }
        return validatePublicationChannel(guild, channelId, "validation.log-channel");
    }

    /**
     * @param usage préfixe des clés de texte de l'usage de ce salon
     */
    private ModuleValidationResult validatePublicationChannel(Guild guild, String channelId, String usage) {
        GuildMessageChannel channel = logChannels.apply(guild, channelId).orElse(null);
        if (channel == null) {
            return refuse(usage + ".missing");
        }
        // Un fil archivé reste valable : Discord le rouvre quand le bot y publie.
        if (channel instanceof ThreadChannel thread && thread.isLocked()) {
            return refuse(usage + ".locked");
        }
        if (!hasMessageChannelPermissions(
                guild.getSelfMember(),
                channel,
                Permission.VIEW_CHANNEL,
                Permission.MESSAGE_SEND,
                Permission.MESSAGE_EMBED_LINKS)) {
            return refuse(usage + ".permissions");
        }
        return ModuleValidationResult.success();
    }

    private ModuleValidationResult validateEventSeries(
            Guild guild,
            Member self,
            ModuleConfiguration configuration
    ) {
        EventSeriesSettings settings = EventSeriesSettings.from(configuration);
        if (!self.hasPermission(Permission.CREATE_SCHEDULED_EVENTS)) {
            return refuse("validation.events.permission");
        }

        if (settings.venueChannelId().isPresent()) {
            GuildChannel venue = guild.getGuildChannelById(settings.venueChannelId().get());
            if (venue == null) {
                return refuse("validation.venue.missing");
            }
            if (!venue.getType().isAudio()) {
                return refuse("validation.venue.not-audio");
            }
            if (!self.hasPermission(venue, EventSeriesSettings.venuePermissions(venue.getType()))) {
                return refuse(venue.getType() == ChannelType.STAGE
                        ? "validation.venue.stage"
                        : "validation.venue.permissions");
            }
        }

        if (settings.mentionedRoleId().isPresent() && guild.getRoleById(settings.mentionedRoleId().get()) == null) {
            return refuse("validation.mentioned-role.missing");
        }
        return settings.announcementChannelId().isPresent()
                ? validatePublicationChannel(guild, settings.announcementChannelId().get(), "validation.announcement")
                : ModuleValidationResult.success();
    }

    private ModuleValidationResult validateAutoRole(
            Guild guild,
            Member self,
            ModuleConfiguration configuration
    ) {
        Set<String> targetRoleIds = configuration.roles(ModuleResourcePurpose.TARGET);
        if (targetRoleIds.size() != 1) {
            return refuse("validation.auto-role.required");
        }

        Role role = guild.getRoleById(targetRoleIds.iterator().next());
        if (role == null) {
            return refuse("validation.auto-role.missing");
        }
        if (!self.hasPermission(Permission.MANAGE_ROLES) || !self.canInteract(role)) {
            return refuse("validation.auto-role.forbidden");
        }
        return ModuleValidationResult.success();
    }

    private ModuleValidationResult validateWatchedChannels(
            Guild guild,
            Member self,
            ModuleConfiguration configuration,
            boolean requireMessageManagement
    ) {
        Set<String> channelIds = configuration.channels(ModuleResourcePurpose.WATCHED);
        if (channelIds.isEmpty()) {
            return refuse("validation.channel.required");
        }
        for (String channelId : channelIds) {
            GuildChannel channel = guild.getGuildChannelById(channelId);
            if (!(channel instanceof GuildMessageChannel messageChannel)) {
                return refuse("validation.channel.missing");
            }
            if (!self.hasPermission(messageChannel, Permission.VIEW_CHANNEL)
                    || (requireMessageManagement && !self.hasPermission(messageChannel, Permission.MESSAGE_MANAGE))) {
                return refuse("validation.channel.permissions");
            }
        }
        return ModuleValidationResult.success();
    }

    private ModuleValidationResult validateAntiRaid(
            Guild guild,
            Member self,
            ModuleConfiguration configuration
    ) {
        ModuleValidationResult common = validateAutomaticSanctionCommon(guild, configuration);
        if (!common.valid()) return common;

        ModerationSettings.AntiRaid settings = ModerationSettings.antiRaid(configuration);
        if (!settings.recentAccountEnabled() && !settings.mentionSpamEnabled()) {
            return refuse("validation.anti-raid.no-rule");
        }
        if (settings.recentAccountEnabled()) {
            ModuleValidationResult permission = validateActionPermission(self, settings.recentAccountAction());
            if (!permission.valid()) return permission;
        }
        if (settings.mentionSpamEnabled()) {
            ModuleValidationResult permission = validateActionPermission(self, settings.mentionAction());
            if (!permission.valid()) return permission;
            if (settings.deleteMentionMessage() && !self.hasPermission(Permission.MESSAGE_MANAGE)) {
                return refuse("validation.anti-raid.delete");
            }
        }
        return validateProtectedRoles(guild, configuration);
    }

    private ModuleValidationResult validateMemberAudit(Guild guild, ModuleConfiguration configuration) {
        Set<String> logChannelIds = configuration.channels(ModuleResourcePurpose.LOG);
        if (logChannelIds.size() != 1) {
            return refuse("validation.audit.log-required");
        }
        ModuleValidationResult logChannel = checkLogChannel(guild, logChannelIds.iterator().next());
        if (!logChannel.valid()) return logChannel;

        ModerationSettings.MemberAudit settings = ModerationSettings.memberAudit(configuration);
        if (!settings.watchNickname() && !settings.watchAvatar()) {
            return refuse("validation.audit.nothing");
        }
        return ModuleValidationResult.success();
    }

    private ModuleValidationResult validateAutomaticSanction(
            Guild guild,
            Member self,
            ModuleConfiguration configuration,
            boolean requireChannel,
            boolean requireRole
    ) {
        ModuleValidationResult common = validateAutomaticSanctionCommon(guild, configuration);
        if (!common.valid()) return common;

        ModerationSettings.AutomaticSanction settings = ModerationSettings.automaticSanction(configuration);
        if (settings.action().isEmpty()) {
            return refuse("validation.sanction.no-action");
        }
        ModuleValidationResult permission = validateActionPermission(self, settings.action().get());
        if (!permission.valid()) return permission;

        if (requireChannel) {
            ModuleValidationResult channels = validateWatchedChannels(
                    guild,
                    self,
                    configuration,
                    settings.deleteMessage());
            if (!channels.valid()) return channels;
        }
        if (requireRole) {
            Set<String> roleIds = configuration.roles(ModuleResourcePurpose.WATCHED);
            if (roleIds.isEmpty()) {
                return refuse("validation.trigger-role.required");
            }
            for (String roleId : roleIds) {
                Role role = guild.getRoleById(roleId);
                if (role == null) {
                    return refuse("validation.trigger-role.missing");
                }
            }
        }
        return validateProtectedRoles(guild, configuration);
    }

    private ModuleValidationResult validateAutomaticSanctionCommon(
            Guild guild,
            ModuleConfiguration configuration
    ) {
        if (configuration.logChannelId() == null || configuration.logChannelId().isBlank()) {
            return refuse("validation.log-channel.required");
        }
        return checkLogChannel(guild, configuration.logChannelId());
    }

    private ModuleValidationResult validateActionPermission(Member self, SanctionAction action) {
        Permission permission = switch (action) {
            case LOG_ONLY -> null;
            case TIMEOUT -> Permission.MODERATE_MEMBERS;
            case KICK -> Permission.KICK_MEMBERS;
            case BAN -> Permission.BAN_MEMBERS;
        };
        if (permission != null && !self.hasPermission(permission)) {
            return refuse("validation.permission", permission.getName());
        }
        return ModuleValidationResult.success();
    }

    private ModuleValidationResult validateProtectedRoles(Guild guild, ModuleConfiguration configuration) {
        for (String roleId : configuration.roles(ModuleResourcePurpose.PROTECTED)) {
            if (guild.getRoleById(roleId) == null) {
                return refuse("validation.protected-role.missing");
            }
        }
        return ModuleValidationResult.success();
    }

    private boolean hasUsableVoiceChannel(Guild guild, Member self, Permission... permissions) {
        return guild.getVoiceChannels().stream().anyMatch(channel -> self.hasPermission(channel, permissions));
    }

    private boolean hasUsableMessageChannel(Guild guild, Member self, Permission... permissions) {
        return guild.getChannelCache().stream()
                .filter(GuildMessageChannel.class::isInstance)
                .map(GuildMessageChannel.class::cast)
                .filter(this::isWritableMessageChannel)
                .anyMatch(channel -> hasMessageChannelPermissions(self, channel, permissions));
    }

    private boolean isWritableMessageChannel(GuildMessageChannel channel) {
        return !(channel instanceof ThreadChannel thread) || (!thread.isArchived() && !thread.isLocked());
    }

    private boolean hasMessageChannelPermissions(
            Member self,
            GuildMessageChannel channel,
            Permission... permissions
    ) {
        Permission[] effectivePermissions = Arrays.stream(permissions)
                .map(permission -> channel.getType().isThread() && permission == Permission.MESSAGE_SEND
                        ? Permission.MESSAGE_SEND_IN_THREADS
                        : permission)
                .distinct()
                .toArray(Permission[]::new);
        return self.hasPermission(channel, effectivePermissions);
    }
}
