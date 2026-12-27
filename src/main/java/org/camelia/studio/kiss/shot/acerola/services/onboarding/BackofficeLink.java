package org.camelia.studio.kiss.shot.acerola.services.onboarding;

import org.camelia.studio.kiss.shot.acerola.utils.Configuration;

import java.util.Optional;

/**
 * Adresse de la page d'un serveur dans le backoffice.
 */
public final class BackofficeLink {
    private BackofficeLink() {
    }

    public static Optional<String> forServer(String guildId) {
        return forServer(Configuration.getInstance().getDotenv().get("BACKOFFICE_URL"), guildId);
    }

    /**
     * Discord refuse tout le message si l'adresse d'un bouton est invalide : sans adresse HTTP, pas de bouton.
     */
    static Optional<String> forServer(String baseUrl, String guildId) {
        if (baseUrl == null || !baseUrl.strip().matches("https?://\\S+")) {
            return Optional.empty();
        }
        return Optional.of(baseUrl.strip().replaceAll("/+$", "") + "/serveurs/" + guildId);
    }
}
