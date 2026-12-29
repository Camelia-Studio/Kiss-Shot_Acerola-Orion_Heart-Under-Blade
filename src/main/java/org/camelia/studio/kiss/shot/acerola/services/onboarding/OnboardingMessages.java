package org.camelia.studio.kiss.shot.acerola.services.onboarding;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import org.camelia.studio.kiss.shot.acerola.models.ModuleType;
import org.camelia.studio.kiss.shot.acerola.models.ServerArrival;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.utils.Messages;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Contenu des messages d'accueil et de {@code /onboarding}.
 */
public final class OnboardingMessages {
    public static final String ACTION_PREFIX = "onboarding:";
    public static final String LOCALE_PREFIX = ACTION_PREFIX + "locale:";
    public static final String RESET = ACTION_PREFIX + "reset";
    public static final String CONFIRM_RESET = ACTION_PREFIX + "reset-confirm";
    public static final String CANCEL_RESET = ACTION_PREFIX + "reset-cancel";

    private static final int COLOR = 0xF1C40F;

    private OnboardingMessages() {
    }

    /**
     * Message d'accueil public. Sans embed : le bot n'a pas toujours le droit d'en publier.
     */
    public static MessageCreateData welcome(ServerLocale locale, ServerArrival arrival, Optional<String> backofficeUrl) {
        boolean returned = arrival == ServerArrival.RETURNED;
        List<Button> buttons = new ArrayList<>();
        backofficeUrl.ifPresent(url -> buttons.add(backofficeButton(locale, url)));
        if (returned) {
            buttons.add(resetButton(locale));
        }
        return message(bilingual(locale, returned ? "welcome.returned" : "welcome.new"), buttons);
    }

    /**
     * Repli en message privé. Pas de bouton d'action : hors du serveur, il ne saurait pas sur lequel agir.
     */
    public static MessageCreateData ownerWelcome(
            ServerLocale locale,
            ServerArrival arrival,
            String guildName,
            Optional<String> backofficeUrl
    ) {
        String key = arrival == ServerArrival.RETURNED ? "welcome.owner.returned" : "welcome.owner.new";
        return message(
                bilingual(locale, key, guildName),
                backofficeUrl.map(url -> List.of(backofficeButton(locale, url))).orElse(List.of()));
    }

    /**
     * La langue détectée à l'arrivée peut être fausse : le texte est donné dans les deux, la détectée d'abord.
     */
    private static String bilingual(ServerLocale locale, String key, Object... arguments) {
        ServerLocale other = locale == ServerLocale.FRENCH ? ServerLocale.ENGLISH : ServerLocale.FRENCH;
        return String.join("\n\n",
                Messages.get(locale, key, arguments),
                Messages.get(other, key, arguments),
                Messages.get(locale, "welcome.other-language"));
    }

    public static View dashboard(ServerLocale locale, Predicate<Permission> granted, Optional<String> backofficeUrl) {
        MessageEmbed embed = new EmbedBuilder()
                .setTitle(Messages.get(locale, "onboarding.title"))
                .setColor(COLOR)
                .setDescription(String.join("\n\n",
                        Messages.get(locale, "onboarding.intro"),
                        "**" + Messages.get(locale, "onboarding.permissions") + "**\n" + permissions(locale, granted),
                        Messages.get(locale, backofficeUrl.isPresent()
                                ? "onboarding.next.backoffice"
                                : "onboarding.next.config")))
                .setFooter(Messages.get(locale, "onboarding.permissions.note"))
                .build();

        List<Button> actions = new ArrayList<>();
        backofficeUrl.ifPresent(url -> actions.add(backofficeButton(locale, url)));
        actions.add(resetButton(locale));

        return new View(embed, List.of(
                ActionRow.of(
                        localeButton(ServerLocale.FRENCH, "Français", locale),
                        localeButton(ServerLocale.ENGLISH, "English", locale)),
                ActionRow.of(actions)));
    }

    public static ActionRow resetConfirmation(ServerLocale locale) {
        return ActionRow.of(
                Button.danger(CONFIRM_RESET, Messages.get(locale, "button.reset.confirm")),
                Button.secondary(CANCEL_RESET, Messages.get(locale, "button.reset.cancel")));
    }

    private static String permissions(ServerLocale locale, Predicate<Permission> granted) {
        List<String> ready = new ArrayList<>();
        List<String> lines = new ArrayList<>();
        for (ModuleType module : ModuleType.values()) {
            String label = Messages.get(locale, "module." + module.name());
            ModulePermissions missing = ModulePermissions.of(module).missing(granted);
            if (!missing.required().isEmpty()) {
                lines.add(Messages.get(
                        locale, "onboarding.permissions.missing", label, names(locale, missing.required())));
            }
            if (!missing.byAction().isEmpty()) {
                lines.add(Messages.get(
                        locale, "onboarding.permissions.by-action", label, names(locale, missing.byAction())));
            }
            if (missing.required().isEmpty() && missing.byAction().isEmpty()) {
                ready.add(label);
            }
        }
        if (!ready.isEmpty()) {
            lines.addFirst(Messages.get(locale, "onboarding.permissions.ready", String.join(", ", ready)));
        }
        return String.join("\n", lines);
    }

    private static String names(ServerLocale locale, List<Permission> permissions) {
        return permissions.stream()
                .map(permission -> "*" + Messages.get(locale, "permission." + permission.name()) + "*")
                .collect(Collectors.joining(", "));
    }

    private static Button localeButton(ServerLocale target, String label, ServerLocale current) {
        String id = LOCALE_PREFIX + target.code();
        return target == current
                ? Button.primary(id, label).asDisabled()
                : Button.secondary(id, label);
    }

    private static Button backofficeButton(ServerLocale locale, String url) {
        return Button.link(url, Messages.get(locale, "button.backoffice"));
    }

    private static Button resetButton(ServerLocale locale) {
        return Button.danger(RESET, Messages.get(locale, "button.reset"));
    }

    private static MessageCreateData message(String content, List<Button> buttons) {
        MessageCreateBuilder builder = new MessageCreateBuilder()
                .setContent(content)
                .setAllowedMentions(List.of());
        if (!buttons.isEmpty()) {
            builder.setComponents(ActionRow.of(buttons));
        }
        return builder.build();
    }

    public record View(MessageEmbed embed, List<ActionRow> components) {
    }
}
