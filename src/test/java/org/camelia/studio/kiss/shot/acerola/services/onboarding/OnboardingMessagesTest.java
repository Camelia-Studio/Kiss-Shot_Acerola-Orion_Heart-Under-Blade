package org.camelia.studio.kiss.shot.acerola.services.onboarding;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import org.camelia.studio.kiss.shot.acerola.models.ServerArrival;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OnboardingMessagesTest {
    private static final Optional<String> URL = Optional.of("https://example.org/backoffice/serveurs/1");

    @Test
    void aNewServerIsNotOfferedAReset() {
        MessageCreateData message = OnboardingMessages.welcome(ServerLocale.FRENCH, ServerArrival.NEW, URL);

        assertTrue(message.getContent().contains("/onboarding"));
        assertEquals(List.of("https://example.org/backoffice/serveurs/1"), targets(message));
    }

    @Test
    void theWelcomeIsWrittenInBothLanguagesDetectedFirst() {
        for (ServerArrival arrival : List.of(ServerArrival.NEW, ServerArrival.RETURNED)) {
            String content = OnboardingMessages.welcome(ServerLocale.ENGLISH, arrival, URL).getContent();
            String french = arrival == ServerArrival.NEW ? "Merci d'avoir invité" : "est de retour";
            String english = arrival == ServerArrival.NEW ? "Thanks for inviting" : "is back";

            assertTrue(content.indexOf(english) >= 0 && content.indexOf(english) < content.indexOf(french), content);
            assertTrue(content.length() <= 2000);
        }
    }

    @Test
    void aReturningServerCanStartOver() {
        MessageCreateData message = OnboardingMessages.welcome(ServerLocale.ENGLISH, ServerArrival.RETURNED, URL);

        assertTrue(message.getContent().contains("Kiss-Shot is back"));
        assertTrue(targets(message).contains(OnboardingMessages.RESET));
    }

    @Test
    void thePrivateMessageNamesTheServerAndHasNoServerAction() {
        MessageCreateData message = OnboardingMessages.ownerWelcome(
                ServerLocale.FRENCH, ServerArrival.RETURNED, "100 % Camélia", URL);

        assertTrue(message.getContent().contains("100 % Camélia"));
        assertFalse(targets(message).contains(OnboardingMessages.RESET));
    }

    @Test
    void aMissingBackofficeAddressRemovesTheButton() {
        assertEquals(List.of(), targets(OnboardingMessages.welcome(
                ServerLocale.FRENCH, ServerArrival.NEW, Optional.empty())));

        OnboardingMessages.View view = OnboardingMessages.dashboard(
                ServerLocale.FRENCH, permission -> true, Optional.empty());
        assertTrue(view.embed().getDescription().contains("Utilisez `/config`"));
    }

    @Test
    void theDashboardListsMissingPermissionsByModule() {
        String description = OnboardingMessages.dashboard(
                ServerLocale.FRENCH,
                permission -> permission != Permission.MANAGE_ROLES && permission != Permission.BAN_MEMBERS,
                URL).embed().getDescription();

        assertTrue(description.contains("⚠️ **Rôle automatique** : il manque *Gérer les rôles*"), description);
        assertTrue(description.contains(
                "ℹ️ **Anti-raid** : selon la sanction choisie, il faudra aussi *Bannir des membres*"), description);
        assertTrue(description.contains("✅ **Prêts** : Avertissements, Musique"), description);
    }

    /**
     * Aucune permission accordée : le pire cas doit être traduit et tenir dans un embed.
     */
    @ParameterizedTest
    @EnumSource(ServerLocale.class)
    void theDashboardStaysValidWithoutAnyPermission(ServerLocale locale) {
        OnboardingMessages.View view = OnboardingMessages.dashboard(locale, permission -> false, URL);

        assertTrue(view.embed().isSendable());
        Button current = buttons(view.components())
                .filter(button -> (OnboardingMessages.LOCALE_PREFIX + locale.code()).equals(button.getCustomId()))
                .findFirst()
                .orElseThrow();
        assertTrue(current.isDisabled(), "La langue actuelle ne doit pas être proposée.");
    }

    private static List<String> targets(MessageCreateData message) {
        return message.getComponents().stream()
                .flatMap(component -> component.asActionRow().getButtons().stream())
                .map(button -> Objects.requireNonNullElse(button.getUrl(), button.getCustomId()))
                .toList();
    }

    private static Stream<Button> buttons(List<ActionRow> rows) {
        return rows.stream().flatMap(row -> row.getButtons().stream());
    }
}
