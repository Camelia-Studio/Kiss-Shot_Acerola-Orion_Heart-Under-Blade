package org.camelia.studio.kiss.shot.acerola.api;

import com.fasterxml.jackson.databind.JsonNode;
import org.camelia.studio.kiss.shot.acerola.models.DiscordServer;
import org.camelia.studio.kiss.shot.acerola.models.DiscordServerLifecycle;
import org.camelia.studio.kiss.shot.acerola.models.ServerArrival;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.models.ServerRegistration;
import org.camelia.studio.kiss.shot.acerola.models.ServerSynchronization;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Cycle de vie des serveurs et salon de logs (routes {@code /servers}).
 */
public class ServerApi {
    // Identifiant au format Discord (15 à 20 chiffres) qu'aucun serveur ne porte.
    private static final String PROBE_DISCORD_ID = "000000000000000";

    private final ApiClient client;

    public ServerApi(ApiClient client) {
        this.client = client;
    }

    /**
     * Aligne l'API sur les serveurs vus par le bot.
     */
    public ServerSynchronization synchronize(
            Collection<String> activeDiscordIds,
            Collection<String> unavailableDiscordIds
    ) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("activeIds", Set.copyOf(activeDiscordIds));
        body.put("unavailableIds", Set.copyOf(unavailableDiscordIds));
        JsonNode response = client.post("/servers/sync", body);

        // Une réponse sans ces champs n'est pas celle de l'API : ne pas la prendre pour un succès.
        if (!response.path("registered").isInt() || !response.path("left").isArray()) {
            throw new ApiException("Réponse de synchronisation inattendue : " + response, null);
        }
        List<String> left = new ArrayList<>();
        response.path("left").forEach(id -> left.add(id.asText()));
        return new ServerSynchronization(response.path("registered").asInt(), left);
    }

    /**
     * Arrivée du bot : crée le serveur ou le repasse {@code ACTIVE}. Idempotent.
     */
    public DiscordServer register(String discordId) {
        return toServer(client.put("/servers/" + discordId, Map.of()));
    }

    /**
     * Le bot vient d'être invité. À réserver à {@code GuildJoinEvent} : au retour après un départ, l'API désactive
     * les modules du serveur (réglages conservés). La langue ne sert que si le serveur est nouveau.
     */
    public ServerRegistration join(String discordId, ServerLocale initialLocale) {
        JsonNode response = client.put(
                "/servers/" + discordId,
                Map.of("joined", true, "locale", initialLocale.code()));
        return new ServerRegistration(
                toServer(response),
                ServerArrival.valueOf(response.path("arrival").asText()));
    }

    public Optional<ServerLocale> findLocale(String discordId) {
        return client.getIfExists("/servers/" + discordId)
                .map(node -> ServerLocale.fromCode(node.path("locale").asText()));
    }

    public DiscordServer changeLocale(String discordId, ServerLocale locale, String actorId) {
        return toServer(client.put(
                "/servers/" + discordId + "/locale",
                Map.of("actorId", actorId, "locale", locale.code())));
    }

    /**
     * Efface la configuration du serveur. Les avertissements, la langue et l'historique sont conservés.
     */
    public DiscordServer reset(String discordId, String actorId) {
        return toServer(client.post("/servers/" + discordId + "/reset", Map.of("actorId", actorId)));
    }

    /** Supprime immédiatement et définitivement toutes les données du serveur. */
    public void erase(String discordId, String actorId) {
        client.post("/servers/" + discordId + "/erase", Map.of("actorId", actorId));
    }

    /** Jours de conservation des données d'un serveur après le départ du bot. */
    public int retentionDays() {
        JsonNode response = client.get("/servers/retention");
        if (!response.path("days").isInt()) {
            throw new ApiException("Durée de conservation illisible : " + response, null);
        }
        return response.path("days").asInt();
    }

    public DiscordServer markLeft(String discordId) {
        return toServer(client.post("/servers/" + discordId + "/leave", Map.of()));
    }

    public DiscordServer setLogChannel(String discordId, String channelId, String actorId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("actorId", actorId);
        body.put("channelId", channelId);
        return toServer(client.put("/servers/" + discordId + "/log-channel", body));
    }

    /**
     * L'API n'expose pas de route de santé : la lecture d'un serveur qui n'existe pas traverse l'authentification
     * et la base sans rien modifier. Un {@code 404} prouve donc que l'API répond ; toute autre erreur (réseau,
     * 5xx, jeton refusé) la rend inutilisable pour le bot.
     */
    public boolean isAvailable() {
        try {
            client.getIfExists("/servers/" + PROBE_DISCORD_ID);
            return true;
        } catch (ApiException exception) {
            return false;
        }
    }

    private static DiscordServer toServer(JsonNode node) {
        return new DiscordServer(
                node.path("discordId").asText(),
                DiscordServerLifecycle.valueOf(node.path("lifecycle").asText()),
                ApiJson.nullableInstant(node.path("joinedAt")),
                ApiJson.nullableInstant(node.path("leftAt")),
                node.path("locale").asText(),
                ApiJson.nullableText(node.path("logChannelId")));
    }
}
