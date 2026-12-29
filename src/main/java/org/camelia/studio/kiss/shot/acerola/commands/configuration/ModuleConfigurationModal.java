package org.camelia.studio.kiss.shot.acerola.commands.configuration;

import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.selections.EntitySelectMenu;
import net.dv8tion.jda.api.components.selections.EntitySelectMenu.DefaultValue;
import net.dv8tion.jda.api.components.selections.EntitySelectMenu.SelectTarget;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.interactions.modals.ModalMapping;
import net.dv8tion.jda.api.modals.Modal;
import org.camelia.studio.kiss.shot.acerola.models.ModuleResourcePurpose;
import org.camelia.studio.kiss.shot.acerola.models.ModuleSetting;
import org.camelia.studio.kiss.shot.acerola.models.ModuleType;
import org.camelia.studio.kiss.shot.acerola.models.SanctionAction;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.services.configuration.ModuleConfiguration;
import org.camelia.studio.kiss.shot.acerola.services.configuration.ModuleConfigurationSettings;
import org.camelia.studio.kiss.shot.acerola.services.moderation.ModerationSettings;
import org.camelia.studio.kiss.shot.acerola.utils.LocalizedException;
import org.camelia.studio.kiss.shot.acerola.utils.Messages;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

public final class ModuleConfigurationModal {
    private static final String MODAL_PREFIX = "config:";
    private static final String TARGET_ROLE = "target_role";
    private static final String WATCHED_ROLES = "watched_roles";
    private static final String PROTECTED_ROLES = "protected_roles";
    private static final String WATCHED_CHANNELS = "watched_channels";
    private static final String EXCLUDED_CHANNELS = "excluded_channels";
    private static final String LOG_CHANNEL = "log_channel";
    private static final String RULE_MODE = "rule_mode";
    private static final String ACCOUNT_AGE_DAYS = "account_age_days";
    private static final String MENTION_LIMIT = "mention_limit";
    private static final String MENTION_WINDOW_SECONDS = "mention_window_seconds";
    private static final String TIMEOUT_SECONDS = "timeout_seconds";
    private static final String DELETE_MESSAGE = "delete_message";
    private static final String SANCTION_ACTION = "sanction_action";
    private static final String BAN_HISTORY_DAYS = "ban_history_days";
    private static final String WATCH_NICKNAME = "watch_nickname";
    private static final String WATCH_AVATAR = "watch_avatar";
    private static final int MAX_SELECTIONS = 25;

    private ModuleConfigurationModal() {
    }

    public static boolean requiresConfigurationForActivation(ModuleType module) {
        return switch (module) {
            case AUTO_ROLE,
                 INTEGRATION_REMOVAL,
                 ANTI_RAID,
                 AUTO_SANCTION_CHANNEL,
                 AUTO_SANCTION_ROLE,
                 MEMBER_AUDIT -> true;
            default -> false;
        };
    }

    public static boolean hasEditableSettings(ModuleType module) {
        return module == ModuleType.LINK_ENRICHMENT || requiresConfigurationForActivation(module);
    }

    public static Modal create(
            Guild guild,
            ModuleConfiguration configuration,
            SubmissionAction action
    ) {
        return create(guild, configuration, action, defaultSection(configuration.module()));
    }

    public static Modal create(
            Guild guild,
            ModuleConfiguration configuration,
            SubmissionAction action,
            Section section
    ) {
        return create(ServerLocale.FRENCH, guild, configuration, action, section);
    }

    public static Modal create(
            ServerLocale locale,
            Guild guild,
            ModuleConfiguration configuration,
            SubmissionAction action,
            Section section
    ) {
        ModuleType module = configuration.module();
        if (!supportsSection(module, section)) {
            throw new IllegalArgumentException("Section de configuration incompatible avec ce module");
        }
        Modal.Builder modal = Modal.create(
                MODAL_PREFIX + action.id() + ":" + module.name() + ":" + section.name(),
                modalTitle(locale, module, section));

        switch (section) {
            case DEFAULT -> {
                if (module == ModuleType.AUTO_ROLE) modal.addComponents(roleSelector(
                        locale,
                        guild,
                        TARGET_ROLE,
                        "modal.target-role",
                        configuration.roles(ModuleResourcePurpose.TARGET),
                        true,
                        1));
                else if (module == ModuleType.INTEGRATION_REMOVAL) modal.addComponents(channelSelector(
                        locale,
                        guild,
                        WATCHED_CHANNELS,
                        "modal.integration-channels",
                        configuration.channels(ModuleResourcePurpose.WATCHED),
                        true,
                        MAX_SELECTIONS));
                else if (module == ModuleType.LINK_ENRICHMENT) modal.addComponents(channelSelector(
                        locale,
                        guild,
                        EXCLUDED_CHANNELS,
                        "modal.excluded-channels",
                        configuration.channels(ModuleResourcePurpose.EXCLUDED),
                        false,
                        MAX_SELECTIONS));
                else if (module == ModuleType.MEMBER_AUDIT) addMemberAuditSettings(locale, modal, configuration);
                else throw new IllegalArgumentException("Section de configuration incompatible avec ce module");
            }
            case RESOURCES -> {
                if (module == ModuleType.MEMBER_AUDIT) {
                    modal.addComponents(memberAuditLogChannelSelector(locale, guild, configuration));
                } else {
                    modal.addComponents(
                            logChannelSelector(locale, guild, configuration.logChannelId()),
                            protectedRolesSelector(locale, guild, configuration));
                }
            }
            case TRIGGERS -> {
                if (module == ModuleType.AUTO_SANCTION_CHANNEL) modal.addComponents(channelSelector(
                        locale,
                        guild,
                        WATCHED_CHANNELS,
                        "modal.trigger-channels",
                        configuration.channels(ModuleResourcePurpose.WATCHED),
                        true,
                        MAX_SELECTIONS));
                else if (module == ModuleType.AUTO_SANCTION_ROLE) modal.addComponents(roleSelector(
                        locale,
                        guild,
                        WATCHED_ROLES,
                        "modal.trigger-roles",
                        configuration.roles(ModuleResourcePurpose.WATCHED),
                        true,
                        MAX_SELECTIONS));
                else throw new IllegalArgumentException("Section de déclencheurs incompatible avec ce module");
            }
            case RECENT_ACCOUNT -> addRecentAccountSettings(locale, modal, configuration);
            case MENTION_SPAM -> addMentionSpamSettings(locale, modal, configuration);
            case SANCTION -> addSanctionSettings(locale, modal, configuration);
        }

        return modal.build();
    }

    public static Optional<Submission> submissionFrom(String modalId) {
        if (modalId == null || !modalId.startsWith(MODAL_PREFIX)) {
            return Optional.empty();
        }
        String[] parts = modalId.substring(MODAL_PREFIX.length()).split(":", 3);
        if (parts.length < 2) {
            return Optional.empty();
        }
        try {
            SubmissionAction action = SubmissionAction.fromId(parts[0]);
            ModuleType module = ModuleType.valueOf(parts[1]);
            Section section = parts.length == 3 ? Section.valueOf(parts[2]) : defaultSection(module);
            return hasEditableSettings(module) && supportsSection(module, section)
                    ? Optional.of(new Submission(action, module, section))
                    : Optional.empty();
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
    }

    public static ModuleConfigurationSettings settingsFrom(ModalInteractionEvent event, ModuleType module) {
        return settingsFrom(event, module, defaultSection(module));
    }

    public static ModuleConfigurationSettings settingsFrom(
            ModalInteractionEvent event,
            ModuleType module,
            Section section
    ) {
        if (!supportsSection(module, section)) {
            throw new IllegalArgumentException("Section de configuration incompatible avec ce module");
        }
        Map<ModuleResourcePurpose, Set<String>> roles = new EnumMap<>(ModuleResourcePurpose.class);
        Map<ModuleResourcePurpose, Set<String>> channels = new EnumMap<>(ModuleResourcePurpose.class);
        String logChannelId = null;

        Map<ModuleSetting, String> settings = Map.of();

        switch (section) {
            case DEFAULT -> {
                if (module == ModuleType.AUTO_ROLE) roles.put(
                        ModuleResourcePurpose.TARGET,
                        selectedRoleIds(event, TARGET_ROLE));
                else if (module == ModuleType.INTEGRATION_REMOVAL) channels.put(
                        ModuleResourcePurpose.WATCHED,
                        selectedChannelIds(event, WATCHED_CHANNELS));
                else if (module == ModuleType.LINK_ENRICHMENT) channels.put(
                        ModuleResourcePurpose.EXCLUDED,
                        selectedChannelIds(event, EXCLUDED_CHANNELS));
                else if (module == ModuleType.MEMBER_AUDIT) settings = memberAuditSettings(event);
                else throw new IllegalArgumentException("Section de configuration incompatible avec ce module");
            }
            case RESOURCES -> {
                if (module == ModuleType.MEMBER_AUDIT) {
                    channels.put(ModuleResourcePurpose.LOG, selectedChannelIds(event, LOG_CHANNEL));
                } else {
                    logChannelId = selectedChannelId(event, LOG_CHANNEL);
                    roles.put(ModuleResourcePurpose.PROTECTED, selectedRoleIds(event, PROTECTED_ROLES));
                }
            }
            case TRIGGERS -> {
                if (module == ModuleType.AUTO_SANCTION_CHANNEL) channels.put(
                        ModuleResourcePurpose.WATCHED,
                        selectedChannelIds(event, WATCHED_CHANNELS));
                else if (module == ModuleType.AUTO_SANCTION_ROLE) roles.put(
                        ModuleResourcePurpose.WATCHED,
                        selectedRoleIds(event, WATCHED_ROLES));
                else throw new IllegalArgumentException("Section de déclencheurs incompatible avec ce module");
            }
            case RECENT_ACCOUNT -> settings = recentAccountSettings(event);
            case MENTION_SPAM -> settings = mentionSpamSettings(event);
            case SANCTION -> settings = sanctionSettings(event, module);
        }

        return new ModuleConfigurationSettings(logChannelId, roles, channels, settings);
    }

    private static void addMemberAuditSettings(
            ServerLocale locale, Modal.Builder modal, ModuleConfiguration configuration) {
        ModerationSettings.MemberAudit settings = ModerationSettings.memberAudit(configuration);
        modal.addComponents(
                booleanSelector(locale, WATCH_NICKNAME, "modal.watch-nickname", "modal.watch-nickname.help",
                        settings.watchNickname()),
                booleanSelector(locale, WATCH_AVATAR, "modal.watch-avatar", "modal.watch-avatar.help",
                        settings.watchAvatar()));
    }

    private static Map<ModuleSetting, String> memberAuditSettings(ModalInteractionEvent event) {
        boolean watchNickname = Boolean.parseBoolean(selectedString(event, WATCH_NICKNAME));
        boolean watchAvatar = Boolean.parseBoolean(selectedString(event, WATCH_AVATAR));
        if (!watchNickname && !watchAvatar) {
            throw new LocalizedException("modal.error.nothing-watched");
        }
        return ModerationSettings.memberAuditValues(watchNickname, watchAvatar);
    }

    private static void addRecentAccountSettings(
            ServerLocale locale, Modal.Builder modal, ModuleConfiguration configuration) {
        ModerationSettings.AntiRaid settings = ModerationSettings.antiRaid(configuration);
        modal.addComponents(
                ruleModeSelector(locale, settings.recentAccountEnabled(), settings.recentAccountAction()),
                numberInput(
                        locale,
                        ACCOUNT_AGE_DAYS,
                        "modal.account-age",
                        settings.recentAccountMaximumAgeDays(),
                        true),
                numberInput(
                        locale,
                        TIMEOUT_SECONDS,
                        "modal.timeout",
                        Math.toIntExact(settings.recentAccountTimeout().toSeconds()),
                        false));
    }

    private static void addMentionSpamSettings(
            ServerLocale locale, Modal.Builder modal, ModuleConfiguration configuration) {
        ModerationSettings.AntiRaid settings = ModerationSettings.antiRaid(configuration);
        modal.addComponents(
                ruleModeSelector(locale, settings.mentionSpamEnabled(), settings.mentionAction()),
                numberInput(
                        locale,
                        MENTION_LIMIT,
                        "modal.mention-limit",
                        settings.mentionLimit(),
                        true),
                numberInput(
                        locale,
                        MENTION_WINDOW_SECONDS,
                        "modal.mention-window",
                        Math.toIntExact(settings.mentionWindow().toSeconds()),
                        true),
                numberInput(
                        locale,
                        TIMEOUT_SECONDS,
                        "modal.timeout",
                        Math.toIntExact(settings.mentionTimeout().toSeconds()),
                        false),
                booleanSelector(
                        locale,
                        DELETE_MESSAGE,
                        "modal.delete-message",
                        "modal.delete-threshold.help",
                        settings.deleteMentionMessage()));
    }

    private static void addSanctionSettings(
            ServerLocale locale, Modal.Builder modal, ModuleConfiguration configuration) {
        ModerationSettings.AutomaticSanction settings = ModerationSettings.automaticSanction(configuration);
        modal.addComponents(
                actionSelector(locale, settings.action().orElse(null)),
                numberInput(
                        locale,
                        TIMEOUT_SECONDS,
                        "modal.timeout",
                        Math.toIntExact(settings.timeout().toSeconds()),
                        false),
                numberInput(
                        locale,
                        BAN_HISTORY_DAYS,
                        "modal.ban-history",
                        settings.banHistoryDays(),
                        true));
        if (configuration.module() == ModuleType.AUTO_SANCTION_CHANNEL) {
            modal.addComponents(booleanSelector(
                    locale,
                    DELETE_MESSAGE,
                    "modal.delete-message",
                    "modal.delete-trigger.help",
                    settings.deleteMessage()));
        }
    }

    private static Map<ModuleSetting, String> recentAccountSettings(ModalInteractionEvent event) {
        RuleMode mode = selectedRuleMode(event);
        int ageDays = positiveInt(event, ACCOUNT_AGE_DAYS, "account-age");
        int timeoutSeconds = timeoutSeconds(event, mode.action());
        return ModerationSettings.recentAccountValues(mode.enabled(), ageDays, mode.action(), timeoutSeconds);
    }

    private static Map<ModuleSetting, String> mentionSpamSettings(ModalInteractionEvent event) {
        RuleMode mode = selectedRuleMode(event);
        int mentionLimit = positiveInt(event, MENTION_LIMIT, "mention-limit");
        int windowSeconds = positiveInt(event, MENTION_WINDOW_SECONDS, "mention-window");
        int timeoutSeconds = timeoutSeconds(event, mode.action());
        boolean deleteMessage = Boolean.parseBoolean(selectedString(event, DELETE_MESSAGE));
        return ModerationSettings.mentionSpamValues(
                mode.enabled(),
                mentionLimit,
                windowSeconds,
                mode.action(),
                timeoutSeconds,
                deleteMessage);
    }

    private static Map<ModuleSetting, String> sanctionSettings(
            ModalInteractionEvent event,
            ModuleType module
    ) {
        SanctionAction action = SanctionAction.valueOf(selectedString(event, SANCTION_ACTION));
        int timeoutSeconds = timeoutSeconds(event, action);
        int historyDays = nonNegativeInt(event, BAN_HISTORY_DAYS, "ban-history");
        if (historyDays > ModerationSettings.MAX_BAN_HISTORY_DAYS) {
            throw new LocalizedException("modal.error.ban-history");
        }
        boolean deleteMessage = module == ModuleType.AUTO_SANCTION_CHANNEL
                && Boolean.parseBoolean(selectedString(event, DELETE_MESSAGE));
        return ModerationSettings.automaticSanctionValues(action, timeoutSeconds, historyDays, deleteMessage);
    }

    private static int timeoutSeconds(ModalInteractionEvent event, SanctionAction action) {
        String raw = optionalString(event, TIMEOUT_SECONDS);
        if (raw.isBlank()) {
            if (action == SanctionAction.TIMEOUT) {
                throw new LocalizedException("modal.error.timeout-required");
            }
            return 600;
        }
        int seconds = parseInt(raw, "timeout");
        if (seconds <= 0 || seconds > ModerationSettings.MAX_TIMEOUT_SECONDS) {
            throw new LocalizedException("modal.error.timeout-range");
        }
        return seconds;
    }

    private static int positiveInt(ModalInteractionEvent event, String id, String field) {
        int value = parseInt(selectedString(event, id), field);
        if (value <= 0) {
            throw new LocalizedException("modal.error." + field + ".positive");
        }
        return value;
    }

    private static int nonNegativeInt(ModalInteractionEvent event, String id, String field) {
        int value = parseInt(selectedString(event, id), field);
        if (value < 0) {
            throw new LocalizedException("modal.error." + field + ".negative");
        }
        return value;
    }

    private static int parseInt(String raw, String field) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException exception) {
            throw new LocalizedException("modal.error." + field + ".number");
        }
    }

    private static RuleMode selectedRuleMode(ModalInteractionEvent event) {
        String raw = selectedString(event, RULE_MODE);
        if (raw.startsWith("DISABLED_")) {
            return new RuleMode(false, SanctionAction.valueOf(raw.substring("DISABLED_".length())));
        }
        return new RuleMode(true, SanctionAction.valueOf(raw));
    }

    private static Label ruleModeSelector(ServerLocale locale, boolean enabled, SanctionAction action) {
        String disabledValue = "DISABLED_" + action.name();
        StringSelectMenu menu = actionOptions(locale, StringSelectMenu.create(RULE_MODE))
                .addOption(Messages.get(locale, "modal.rule.disabled"), disabledValue)
                .setRequiredRange(1, 1)
                .setDefaultValues(enabled ? action.name() : disabledValue)
                .build();
        return Label.of(Messages.get(locale, "modal.rule"), Messages.get(locale, "modal.rule.help"), menu);
    }

    private static Label actionSelector(ServerLocale locale, SanctionAction current) {
        StringSelectMenu.Builder builder = actionOptions(locale, StringSelectMenu.create(SANCTION_ACTION))
                .setRequiredRange(1, 1);
        if (current != null) {
            builder.setDefaultValues(current.name());
        }
        return Label.of(
                Messages.get(locale, "modal.action"),
                Messages.get(locale, "modal.action.help"),
                builder.build());
    }

    private static StringSelectMenu.Builder actionOptions(ServerLocale locale, StringSelectMenu.Builder builder) {
        for (SanctionAction action : List.of(
                SanctionAction.LOG_ONLY, SanctionAction.TIMEOUT, SanctionAction.KICK, SanctionAction.BAN)) {
            builder.addOption(Messages.get(locale, "modal.action." + action.name()), action.name());
        }
        return builder;
    }

    private static Label booleanSelector(
            ServerLocale locale,
            String id,
            String titleKey,
            String descriptionKey,
            boolean current
    ) {
        StringSelectMenu menu = StringSelectMenu.create(id)
                .addOption(Messages.get(locale, "modal.yes"), "true")
                .addOption(Messages.get(locale, "modal.no"), "false")
                .setRequiredRange(1, 1)
                .setDefaultValues(String.valueOf(current))
                .build();
        return Label.of(Messages.get(locale, titleKey), Messages.get(locale, descriptionKey), menu);
    }

    private static Label numberInput(
            ServerLocale locale,
            String id,
            String key,
            int current,
            boolean required
    ) {
        TextInput input = TextInput.create(id, TextInputStyle.SHORT)
                .setRequired(required)
                .setMaxLength(10)
                .setValue(String.valueOf(current))
                .build();
        return Label.of(Messages.get(locale, key), Messages.get(locale, key + ".help"), input);
    }

    private static String selectedString(ModalInteractionEvent event, String id) {
        String value = optionalString(event, id);
        if (value.isBlank()) {
            throw new LocalizedException("modal.error.missing");
        }
        return value;
    }

    private static String optionalString(ModalInteractionEvent event, String id) {
        ModalMapping value = event.getValue(id);
        return value == null ? "" : stringValue(value);
    }

    static String stringValue(ModalMapping value) {
        return switch (value.getType()) {
            case TEXT_INPUT -> {
                String text = value.getAsOptionalString();
                yield text == null ? "" : text;
            }
            case STRING_SELECT -> value.getAsStringList().stream().findFirst().orElse("");
            default -> throw new IllegalArgumentException(
                    "Le composant " + value.getCustomId() + " ne contient pas une valeur textuelle compatible.");
        };
    }

    private static Section defaultSection(ModuleType module) {
        return switch (module) {
            case ANTI_RAID, AUTO_SANCTION_CHANNEL, AUTO_SANCTION_ROLE, MEMBER_AUDIT -> Section.RESOURCES;
            default -> Section.DEFAULT;
        };
    }

    private static boolean supportsSection(ModuleType module, Section section) {
        return switch (section) {
            case DEFAULT -> module == ModuleType.AUTO_ROLE
                    || module == ModuleType.INTEGRATION_REMOVAL
                    || module == ModuleType.LINK_ENRICHMENT
                    || module == ModuleType.MEMBER_AUDIT;
            case RESOURCES -> module == ModuleType.ANTI_RAID
                    || module == ModuleType.AUTO_SANCTION_CHANNEL
                    || module == ModuleType.AUTO_SANCTION_ROLE
                    || module == ModuleType.MEMBER_AUDIT;
            case TRIGGERS -> module == ModuleType.AUTO_SANCTION_CHANNEL
                    || module == ModuleType.AUTO_SANCTION_ROLE;
            case RECENT_ACCOUNT, MENTION_SPAM -> module == ModuleType.ANTI_RAID;
            case SANCTION -> module == ModuleType.AUTO_SANCTION_CHANNEL
                    || module == ModuleType.AUTO_SANCTION_ROLE;
        };
    }

    private static String modalTitle(ServerLocale locale, ModuleType module, Section section) {
        return switch (section) {
            case DEFAULT -> Messages.get(locale, "modal.title.configure", label(locale, module));
            case RESOURCES -> Messages.get(locale, module == ModuleType.MEMBER_AUDIT
                    ? "modal.title.log-channel"
                    : "modal.title.resources");
            case TRIGGERS -> Messages.get(locale, "modal.title.triggers");
            case RECENT_ACCOUNT -> Messages.get(locale, "modal.title.recent");
            case MENTION_SPAM -> Messages.get(locale, "modal.title.mentions");
            case SANCTION -> Messages.get(locale, "modal.title.sanction");
        };
    }

    /** Nom français, pour l'enregistrement des choix de commande ; Discord les traduit de son côté. */
    public static String label(ModuleType module) {
        return label(ServerLocale.FRENCH, module);
    }

    public static String label(ServerLocale locale, ModuleType module) {
        return Messages.get(locale, "module." + module.name());
    }

    private static Label logChannelSelector(ServerLocale locale, Guild guild, String currentId) {
        Set<String> current = currentId == null ? Set.of() : Set.of(currentId);
        return channelSelector(locale, guild, LOG_CHANNEL, "modal.log-channel", current, true, 1);
    }

    /**
     * Salon propre au module, indépendant du salon de logs du serveur.
     */
    private static Label memberAuditLogChannelSelector(
            ServerLocale locale, Guild guild, ModuleConfiguration configuration) {
        return channelSelector(
                locale,
                guild,
                LOG_CHANNEL,
                "modal.audit-log-channel",
                configuration.channels(ModuleResourcePurpose.LOG),
                true,
                1);
    }

    private static Label protectedRolesSelector(
            ServerLocale locale, Guild guild, ModuleConfiguration configuration) {
        return roleSelector(
                locale,
                guild,
                PROTECTED_ROLES,
                "modal.protected-roles",
                configuration.roles(ModuleResourcePurpose.PROTECTED),
                false,
                MAX_SELECTIONS);
    }

    private static Label roleSelector(
            ServerLocale locale,
            Guild guild,
            String id,
            String key,
            Set<String> currentIds,
            boolean required,
            int maxSelections
    ) {
        String title = Messages.get(locale, key);
        EntitySelectMenu.Builder selector = EntitySelectMenu.create(id, SelectTarget.ROLE)
                .setPlaceholder(title)
                .setRequired(required)
                .setRequiredRange(required ? 1 : 0, maxSelections);
        setDefaults(selector, currentIds, guild::getRoleById, DefaultValue::from);
        return Label.of(title, Messages.get(locale, key + ".help"), selector.build());
    }

    private static Label channelSelector(
            ServerLocale locale,
            Guild guild,
            String id,
            String key,
            Set<String> currentIds,
            boolean required,
            int maxSelections
    ) {
        String title = Messages.get(locale, key);
        EntitySelectMenu.Builder selector = EntitySelectMenu.create(id, SelectTarget.CHANNEL)
                .setPlaceholder(title)
                .setChannelTypes(ConfigurationChannelTypes.guildMessageChannels())
                .setRequired(required)
                .setRequiredRange(required ? 1 : 0, maxSelections);
        setDefaults(selector, currentIds, guild::getGuildChannelById, DefaultValue::from);
        return Label.of(title, Messages.get(locale, key + ".help"), selector.build());
    }

    private static <T> void setDefaults(
            EntitySelectMenu.Builder selector,
            Set<String> currentIds,
            Function<String, T> resolver,
            Function<T, DefaultValue> defaultValue
    ) {
        List<DefaultValue> defaults = currentIds.stream()
                .map(resolver)
                .filter(value -> value != null)
                .map(defaultValue)
                .toList();
        if (!defaults.isEmpty()) {
            selector.setDefaultValues(defaults);
        }
    }

    private static Set<String> selectedRoleIds(ModalInteractionEvent event, String id) {
        ModalMapping value = event.getValue(id);
        if (value == null) {
            return Set.of();
        }
        return value.getAsMentions().getRoles().stream()
                .map(Role::getId)
                .collect(Collectors.toUnmodifiableSet());
    }

    private static Set<String> selectedChannelIds(ModalInteractionEvent event, String id) {
        ModalMapping value = event.getValue(id);
        if (value == null) {
            return Set.of();
        }
        return value.getAsMentions().getChannels().stream()
                .map(GuildChannel::getId)
                .collect(Collectors.toUnmodifiableSet());
    }

    private static String selectedChannelId(ModalInteractionEvent event, String id) {
        return selectedChannelIds(event, id).stream().findFirst().orElse(null);
    }

    public enum SubmissionAction {
        ACTIVATE("activate"),
        CONFIGURE("configure");

        private final String id;

        SubmissionAction(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }

        private static SubmissionAction fromId(String id) {
            return Arrays.stream(values())
                    .filter(action -> action.id.equals(id))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Action de modale inconnue"));
        }
    }

    public enum Section {
        DEFAULT,
        RESOURCES,
        TRIGGERS,
        RECENT_ACCOUNT,
        MENTION_SPAM,
        SANCTION
    }

    private record RuleMode(boolean enabled, SanctionAction action) {
    }

    public record Submission(SubmissionAction action, ModuleType module, Section section) {
    }
}
