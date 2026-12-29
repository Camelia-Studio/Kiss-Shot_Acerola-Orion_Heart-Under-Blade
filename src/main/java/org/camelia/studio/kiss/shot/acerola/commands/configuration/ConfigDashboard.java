package org.camelia.studio.kiss.shot.acerola.commands.configuration;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.selections.SelectOption;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.entities.MessageEmbed;
import org.camelia.studio.kiss.shot.acerola.models.ModuleResourcePurpose;
import org.camelia.studio.kiss.shot.acerola.models.ModuleStatus;
import org.camelia.studio.kiss.shot.acerola.models.ModuleType;
import org.camelia.studio.kiss.shot.acerola.models.SanctionAction;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.services.configuration.ModuleConfiguration;
import org.camelia.studio.kiss.shot.acerola.services.events.EventSeriesSettings;
import org.camelia.studio.kiss.shot.acerola.services.moderation.ModerationSettings;
import org.camelia.studio.kiss.shot.acerola.utils.Messages;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

public final class ConfigDashboard {
    public static final String MODULE_SELECTOR_ID = "config:dashboard:module";
    private static final String ACTION_PREFIX = "config:dashboard:";

    private ConfigDashboard() {
    }

    public static View create(
            List<ModuleConfiguration> configurations,
            ModuleType selectedModule,
            String notice
    ) {
        return create(ServerLocale.FRENCH, configurations, selectedModule, notice);
    }

    public static View create(
            ServerLocale locale,
            List<ModuleConfiguration> configurations,
            ModuleType selectedModule,
            String notice
    ) {
        return build(locale, configurations, selectedModule, notice, false, false);
    }

    public static View confirmDisable(
            List<ModuleConfiguration> configurations,
            ModuleType selectedModule
    ) {
        return confirmDisable(ServerLocale.FRENCH, configurations, selectedModule);
    }

    public static View confirmDisable(
            ServerLocale locale,
            List<ModuleConfiguration> configurations,
            ModuleType selectedModule
    ) {
        return build(
                locale,
                configurations,
                selectedModule,
                Messages.get(locale, "dashboard.confirm-disable.notice"),
                true,
                false);
    }

    public static View confirmAutoRoleCatchUp(
            List<ModuleConfiguration> configurations,
            ModuleType selectedModule
    ) {
        return confirmAutoRoleCatchUp(ServerLocale.FRENCH, configurations, selectedModule);
    }

    public static View confirmAutoRoleCatchUp(
            ServerLocale locale,
            List<ModuleConfiguration> configurations,
            ModuleType selectedModule
    ) {
        return build(
                locale,
                configurations,
                selectedModule,
                Messages.get(locale, "dashboard.confirm-catch-up.notice"),
                false,
                true);
    }

    private static View build(
            ServerLocale locale,
            List<ModuleConfiguration> configurations,
            ModuleType selectedModule,
            String notice,
            boolean disableConfirmation,
            boolean catchUpConfirmation
    ) {
        ModuleConfiguration selected = configurations.stream()
                .filter(configuration -> configuration.module() == selectedModule)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Configuration de module introuvable"));

        EmbedBuilder embed = new EmbedBuilder()
                .setTitle(Messages.get(locale, "dashboard.title",
                        ModuleConfigurationModal.label(locale, selected.module())))
                .setDescription(Messages.get(locale, disableConfirmation
                        ? "dashboard.confirm-disable.description"
                        : catchUpConfirmation
                        ? "dashboard.confirm-catch-up.description"
                        : "dashboard.description"))
                .setColor(statusColor(selected.status()))
                .addField(Messages.get(locale, "dashboard.state"),
                        statusIcon(selected.status()) + " " + statusLabel(locale, selected.status()), false);

        if (selected.status() == ModuleStatus.SUSPENDED && selected.suspensionReason() != null) {
            embed.addField(Messages.get(locale, "dashboard.suspension-reason"), selected.suspensionReason(), false);
        }
        addSettings(locale, embed, selected);
        if (notice != null && !notice.isBlank()) {
            embed.setFooter(notice);
        }

        StringSelectMenu selector = StringSelectMenu.create(MODULE_SELECTOR_ID)
                .setPlaceholder(Messages.get(locale, "dashboard.select"))
                .setRequiredRange(1, 1)
                .addOptions(configurations.stream()
                        .sorted(Comparator.comparing(configuration -> configuration.module().ordinal()))
                        .map(configuration -> SelectOption
                                .of(ModuleConfigurationModal.label(locale, configuration.module()),
                                        configuration.module().name())
                                .withDescription(statusLabel(locale, configuration.status()))
                                .withDefault(configuration.module() == selectedModule))
                        .toList())
                .build();

        List<ActionRow> components = new ArrayList<>();
        components.add(ActionRow.of(selector));
        List<Button> buttons = actionButtons(locale, selected, disableConfirmation, catchUpConfirmation);
        if (!buttons.isEmpty()) {
            components.add(ActionRow.of(buttons));
        }
        return new View(embed.build(), List.copyOf(components));
    }

    public static Optional<Action> actionFrom(String componentId) {
        if (componentId == null || !componentId.startsWith(ACTION_PREFIX)) {
            return Optional.empty();
        }
        String[] parts = componentId.substring(ACTION_PREFIX.length()).split(":", 2);
        if (parts.length != 2) {
            return Optional.empty();
        }
        try {
            ActionType type = Arrays.stream(ActionType.values())
                    .filter(action -> action.id.equals(parts[0]))
                    .findFirst()
                    .orElse(null);
            if (type == null) {
                return Optional.empty();
            }
            return Optional.of(new Action(type, ModuleType.valueOf(parts[1])));
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
    }

    private static List<Button> actionButtons(
            ServerLocale locale,
            ModuleConfiguration configuration,
            boolean disableConfirmation,
            boolean catchUpConfirmation
    ) {
        List<Button> buttons = new ArrayList<>();
        ModuleType module = configuration.module();

        if (disableConfirmation) {
            buttons.add(Button.danger(
                    actionId(ActionType.CONFIRM_DISABLE, module),
                    Messages.get(locale, "dashboard.button.confirm-disable")));
            buttons.add(Button.secondary(
                    actionId(ActionType.CANCEL, module), Messages.get(locale, "dashboard.button.cancel")));
            return buttons;
        }
        if (catchUpConfirmation) {
            buttons.add(Button.success(
                    actionId(ActionType.CONFIRM_CATCH_UP_AUTO_ROLE, module),
                    Messages.get(locale, "dashboard.button.confirm-catch-up")));
            buttons.add(Button.secondary(
                    actionId(ActionType.CANCEL, module), Messages.get(locale, "dashboard.button.cancel")));
            return buttons;
        }

        switch (module) {
            case ANTI_RAID -> {
                buttons.add(Button.primary(actionId(ActionType.CONFIGURE_RECENT, module),
                        Messages.get(locale, "dashboard.button.recent")));
                buttons.add(Button.primary(actionId(ActionType.CONFIGURE_MENTIONS, module),
                        Messages.get(locale, "dashboard.button.mentions")));
                buttons.add(Button.secondary(actionId(ActionType.CONFIGURE_RESOURCES, module),
                        Messages.get(locale, "dashboard.button.resources")));
            }
            case AUTO_SANCTION_CHANNEL, AUTO_SANCTION_ROLE -> {
                buttons.add(Button.primary(actionId(ActionType.CONFIGURE_TRIGGERS, module),
                        Messages.get(locale, "dashboard.button.triggers")));
                buttons.add(Button.primary(actionId(ActionType.CONFIGURE_SANCTION, module),
                        Messages.get(locale, "dashboard.button.action")));
                buttons.add(Button.secondary(actionId(ActionType.CONFIGURE_RESOURCES, module),
                        Messages.get(locale, "dashboard.button.resources")));
            }
            case MEMBER_AUDIT -> {
                buttons.add(Button.primary(actionId(ActionType.CONFIGURE, module),
                        Messages.get(locale, "dashboard.button.watched")));
                buttons.add(Button.secondary(actionId(ActionType.CONFIGURE_RESOURCES, module),
                        Messages.get(locale, "dashboard.button.log-channel")));
            }
            default -> {
                if (ModuleConfigurationModal.hasEditableSettings(module)) {
                    buttons.add(Button.primary(actionId(ActionType.CONFIGURE, module),
                            Messages.get(locale, "dashboard.button.configure")));
                }
            }
        }

        if (module == ModuleType.AUTO_ROLE && configuration.status() == ModuleStatus.ACTIVE) {
            buttons.add(Button.secondary(actionId(ActionType.CATCH_UP_AUTO_ROLE, module),
                    Messages.get(locale, "dashboard.button.catch-up")));
        }

        switch (configuration.status()) {
            case DISABLED -> buttons.add(Button.success(actionId(ActionType.ACTIVATE, module),
                    Messages.get(locale, "dashboard.button.activate")));
            case ACTIVE -> buttons.add(Button.danger(actionId(ActionType.DISABLE, module),
                    Messages.get(locale, "dashboard.button.disable")));
            case SUSPENDED -> {
                buttons.add(Button.secondary(actionId(ActionType.REVALIDATE, module),
                        Messages.get(locale, "dashboard.button.revalidate")));
                buttons.add(Button.danger(actionId(ActionType.DISABLE, module),
                        Messages.get(locale, "dashboard.button.disable")));
            }
        }
        return buttons;
    }

    private static String actionId(ActionType action, ModuleType module) {
        return ACTION_PREFIX + action.id + ":" + module.name();
    }

    private static void addSettings(ServerLocale locale, EmbedBuilder embed, ModuleConfiguration configuration) {
        boolean hasSettings = false;
        // L'audit des membres a son propre salon (affiché avec les salons du module) : le salon de logs
        // du serveur ne le concerne pas.
        if (configuration.module() != ModuleType.MEMBER_AUDIT
                && configuration.logChannelId() != null && !configuration.logChannelId().isBlank()) {
            embed.addField(Messages.get(locale, "dashboard.log-channel"),
                    "<#" + configuration.logChannelId() + ">", false);
            hasSettings = true;
        }

        for (Map.Entry<ModuleResourcePurpose, Set<String>> entry : configuration.roleIds().entrySet()) {
            if (!entry.getValue().isEmpty()) {
                embed.addField(
                        Messages.get(locale, "dashboard.role." + entry.getKey().name()),
                        mentions(entry.getValue(), "<@&", ">"),
                        false);
                hasSettings = true;
            }
        }
        for (Map.Entry<ModuleResourcePurpose, Set<String>> entry : configuration.channelIds().entrySet()) {
            if (!entry.getValue().isEmpty()) {
                embed.addField(
                        Messages.get(locale, "dashboard.channel." + entry.getKey().name()),
                        mentions(entry.getValue(), "<#", ">"),
                        false);
                hasSettings = true;
            }
        }

        if (configuration.module() == ModuleType.ANTI_RAID) {
            ModerationSettings.AntiRaid settings = ModerationSettings.antiRaid(configuration);
            embed.addField(
                    Messages.get(locale, "dashboard.recent"),
                    ruleSummary(
                            locale,
                            settings.recentAccountEnabled(),
                            actionLabel(locale, settings.recentAccountAction(),
                                    settings.recentAccountTimeout().toSeconds()),
                            Messages.get(locale, "dashboard.recent.threshold",
                                    settings.recentAccountMaximumAgeDays())),
                    false);
            embed.addField(
                    Messages.get(locale, "dashboard.mentions"),
                    ruleSummary(
                            locale,
                            settings.mentionSpamEnabled(),
                            actionLabel(locale, settings.mentionAction(), settings.mentionTimeout().toSeconds()),
                            Messages.get(locale, "dashboard.mentions.threshold",
                                    settings.mentionLimit(), settings.mentionWindow().toSeconds()))
                            + " · " + Messages.get(locale, "dashboard.mentions.deletion",
                            yesNo(locale, settings.deleteMentionMessage())),
                    false);
            hasSettings = true;
        } else if (configuration.module() == ModuleType.MEMBER_AUDIT) {
            ModerationSettings.MemberAudit settings = ModerationSettings.memberAudit(configuration);
            embed.addField(Messages.get(locale, "dashboard.watched-nicknames"),
                    yesNo(locale, settings.watchNickname()), true);
            embed.addField(Messages.get(locale, "dashboard.watched-avatars"),
                    yesNo(locale, settings.watchAvatar()), true);
            hasSettings = true;
        } else if (configuration.module() == ModuleType.AUTO_SANCTION_CHANNEL
                || configuration.module() == ModuleType.AUTO_SANCTION_ROLE) {
            ModerationSettings.AutomaticSanction settings = ModerationSettings.automaticSanction(configuration);
            embed.addField(
                    Messages.get(locale, "dashboard.sanction.action"),
                    settings.action()
                            .map(action -> actionLabel(locale, action, settings.timeout().toSeconds()))
                            .orElseGet(() -> Messages.get(locale, "dashboard.sanction.none")),
                    false);
            embed.addField(
                    Messages.get(locale, "dashboard.sanction.ban-history"),
                    Messages.get(locale, "dashboard.sanction.history-days", settings.banHistoryDays()),
                    false);
            if (configuration.module() == ModuleType.AUTO_SANCTION_CHANNEL) {
                embed.addField(Messages.get(locale, "dashboard.sanction.delete-message"),
                        yesNo(locale, settings.deleteMessage()), false);
            }
            hasSettings = true;
        } else if (configuration.module() == ModuleType.EVENT_SERIES) {
            EventSeriesSettings settings = EventSeriesSettings.from(configuration);
            embed.addField(
                    Messages.get(locale, "dashboard.series.sessions"),
                    Messages.get(locale, "dashboard.series.summary",
                            settings.intervalDays(), settings.startTime(), settings.timezone(),
                            settings.duration().toMinutes()),
                    false);
            if (!settings.location().isBlank()) {
                embed.addField(Messages.get(locale, "dashboard.series.location"), settings.location(), false);
            }
            if (!settings.keyword().isBlank()) {
                embed.addField(Messages.get(locale, "dashboard.series.keyword"), settings.keyword(), false);
            }
            embed.addField(Messages.get(locale, "dashboard.series.edit"),
                    Messages.get(locale, "dashboard.series.backoffice"), false);
            hasSettings = true;
        }

        if (!hasSettings) {
            embed.addField(Messages.get(locale, "dashboard.settings"),
                    Messages.get(locale, "dashboard.no-settings"), false);
        }
    }

    private static String ruleSummary(ServerLocale locale, boolean enabled, String action, String threshold) {
        return Messages.get(locale, enabled ? "dashboard.enabled" : "dashboard.not-enabled")
                + " · " + threshold + " · " + action;
    }

    private static String yesNo(ServerLocale locale, boolean value) {
        return Messages.get(locale, value ? "dashboard.yes" : "dashboard.no");
    }

    private static String actionLabel(ServerLocale locale, SanctionAction action, long timeoutSeconds) {
        String key = "dashboard.action." + action.name();
        return action == SanctionAction.TIMEOUT
                ? Messages.get(locale, key, timeoutSeconds)
                : Messages.get(locale, key);
    }

    private static String mentions(Set<String> ids, String prefix, String suffix) {
        return ids.stream()
                .sorted()
                .map(id -> prefix + id + suffix)
                .collect(Collectors.joining(" "));
    }

    private static int statusColor(ModuleStatus status) {
        return switch (status) {
            case DISABLED -> 0x95A5A6;
            case ACTIVE -> 0x2ECC71;
            case SUSPENDED -> 0xF39C12;
        };
    }

    private static String statusIcon(ModuleStatus status) {
        return switch (status) {
            case DISABLED -> "⚪";
            case ACTIVE -> "🟢";
            case SUSPENDED -> "🟠";
        };
    }

    private static String statusLabel(ServerLocale locale, ModuleStatus status) {
        return Messages.get(locale, "dashboard.status." + status.name());
    }

    public enum ActionType {
        ACTIVATE("activate"),
        CONFIGURE("configure"),
        CONFIGURE_RECENT("configure-recent"),
        CONFIGURE_MENTIONS("configure-mentions"),
        CONFIGURE_TRIGGERS("configure-triggers"),
        CONFIGURE_SANCTION("configure-sanction"),
        CONFIGURE_RESOURCES("configure-resources"),
        CATCH_UP_AUTO_ROLE("catch-up-auto-role"),
        CONFIRM_CATCH_UP_AUTO_ROLE("confirm-catch-up-auto-role"),
        DISABLE("disable"),
        CONFIRM_DISABLE("confirm-disable"),
        CANCEL("cancel"),
        REVALIDATE("revalidate");

        private final String id;

        ActionType(String id) {
            this.id = id;
        }
    }

    public record Action(ActionType type, ModuleType module) {
    }

    public record View(MessageEmbed embed, List<ActionRow> components) {
    }
}
