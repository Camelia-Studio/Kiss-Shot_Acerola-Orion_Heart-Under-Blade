package org.camelia.studio.kiss.shot.acerola.services.saucy.sites;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import org.camelia.studio.kiss.shot.acerola.services.saucy.SaucyLinkCache;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;

interface MisskeyGateway {
    /**
     * @throws MisskeyRestrictedByServerException si l'instance réserve cette note aux personnes connectées
     * @throws MisskeyRestrictedByUserException si l'auteur réserve cette note aux personnes connectées
     */
    Optional<MisskeyNote> getNote(String baseUrl, String id);

    /**
     * Adresse d'origine d'une note venue d'un autre serveur, telle que l'instance l'indique par redirection.
     */
    Optional<String> findOriginalUrl(String baseUrl, String id);
}

class MisskeyRestrictedByServerException extends RuntimeException {
    MisskeyRestrictedByServerException(String message) {
        super(message);
    }
}

class MisskeyRestrictedByUserException extends RuntimeException {
    MisskeyRestrictedByUserException(String message) {
        super(message);
    }
}

public class MisskeyClient implements MisskeyGateway {
    private static final Logger logger = LoggerFactory.getLogger(MisskeyClient.class);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);
    private static final int MAX_LOGGED_LENGTH = 200;
    private static final String RESTRICTED_BY_SERVER = "CONTENT_RESTRICTED_BY_SERVER";
    private static final String RESTRICTED_BY_USER = "CONTENT_RESTRICTED_BY_USER";

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final SaucyLinkCache<String> cache;

    public MisskeyClient(HttpClient httpClient, ObjectMapper objectMapper, SaucyLinkCache<String> cache) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
        this.cache = cache;
    }

    @Override
    public Optional<MisskeyNote> getNote(String baseUrl, String id) {
        String normalizedBaseUrl = normalizeBaseUrl(baseUrl);
        if (normalizedBaseUrl.isBlank() || id == null || id.isBlank()) {
            return Optional.empty();
        }

        String cacheKey = "misskey:%s:%s".formatted(normalizedBaseUrl, id);
        String json = cache.getIfPresent(cacheKey);
        boolean cacheHit = json != null;
        if (json == null) {
            json = fetchNoteJson(normalizedBaseUrl, id);
            if (json == null) {
                return Optional.empty();
            }
            if (json.isBlank()) {
                logger.warn("Misskey note on {} unavailable: empty response body", normalizedBaseUrl);
                return Optional.empty();
            }
        }

        Optional<MisskeyNote> note = parseUsableNote(json);
        if (note.isEmpty()) {
            logger.warn(
                    "Misskey note on {} unavailable: unexpected response body: {}",
                    normalizedBaseUrl,
                    // Une page d'erreur aide au diagnostic ; du JSON peut porter le contenu d'une note.
                    json.stripLeading().startsWith("{") ? "(JSON)" : excerpt(json)
            );
            if (cacheHit) {
                cache.put(cacheKey, null);
            }

            return Optional.empty();
        }

        if (!cacheHit) {
            cache.put(cacheKey, json);
        }

        return note;
    }

    /**
     * Une instance Misskey redirige les clients ActivityPub vers l'originale d'une note qu'elle n'héberge pas.
     * La redirection n'est pas suivie ici : l'appelant décide si l'instance d'origine est autorisée.
     */
    @Override
    public Optional<String> findOriginalUrl(String baseUrl, String id) {
        String noteUrl = normalizeBaseUrl(baseUrl) + "/notes/" + id;
        try {
            URI noteUri = URI.create(noteUrl);
            HttpRequest request = HttpRequest.newBuilder(noteUri)
                    .timeout(REQUEST_TIMEOUT)
                    .header("Accept", "application/activity+json")
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 300 || response.statusCode() >= 400) {
                return Optional.empty();
            }

            return response.headers().firstValue("Location")
                    .map(location -> noteUri.resolve(location).toString());
        } catch (IllegalArgumentException | IOException exception) {
            logger.warn("Failed to find the original of a Misskey note: {}", exception.getClass().getSimpleName());
            return Optional.empty();
        } catch (InterruptedException interruptedException) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    private Optional<MisskeyNote> parseUsableNote(String json) {
        try {
            MisskeyNote note = objectMapper.readValue(json, MisskeyNote.class);
            if (note == null || note.id() == null || note.id().isBlank()) {
                return Optional.empty();
            }

            return Optional.of(note);
        } catch (IOException ignored) {
            return Optional.empty();
        }
    }

    private String fetchNoteJson(String baseUrl, String id) {
        try {
            String body = objectMapper.writeValueAsString(Map.of("noteId", id));
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/api/notes/show"))
                    .timeout(REQUEST_TIMEOUT)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                String errorCode = misskeyError(response).path("code").asText();
                if (RESTRICTED_BY_SERVER.equals(errorCode)) {
                    throw new MisskeyRestrictedByServerException(errorReason(response));
                }
                if (RESTRICTED_BY_USER.equals(errorCode)) {
                    throw new MisskeyRestrictedByUserException(errorReason(response));
                }

                logger.warn(
                        "Misskey note on {} unavailable: HTTP {}, {}",
                        baseUrl,
                        response.statusCode(),
                        errorReason(response)
                );
                return null;
            }

            return response.body() == null ? "" : response.body();
        } catch (IllegalArgumentException | IOException exception) {
            logger.warn(
                    "Misskey note on {} unavailable: request failed: {}",
                    baseUrl,
                    excerpt(exception.toString())
            );
            return null;
        } catch (InterruptedException interruptedException) {
            Thread.currentThread().interrupt();
            logger.warn("Misskey note on {} unavailable: request interrupted", baseUrl);
            return null;
        }
    }

    /**
     * Misskey décrit ses refus en JSON (ex. CONTENT_RESTRICTED_BY_USER). Sans ce JSON, la réponse vient
     * d'un intermédiaire : l'en-tête cf-mitigated signale alors un blocage par Cloudflare.
     */
    private String errorReason(HttpResponse<String> response) {
        JsonNode error = misskeyError(response);
        if (error.hasNonNull("code")) {
            return excerpt("%s (%s)".formatted(error.path("code").asText(), error.path("message").asText()));
        }

        String cloudflare = response.headers().firstValue("cf-mitigated")
                .map(value -> "blocked by Cloudflare (" + excerpt(value) + "), ")
                .orElse("");
        return cloudflare + "body: " + excerpt(response.body() == null ? "" : response.body());
    }

    private JsonNode misskeyError(HttpResponse<String> response) {
        try {
            return objectMapper.readTree(response.body() == null ? "" : response.body()).path("error");
        } catch (IOException notJson) {
            return MissingNode.getInstance();
        }
    }

    private static String excerpt(String value) {
        String singleLine = value.replaceAll("[\\s\\p{Cntrl}]+", " ").trim();
        return singleLine.length() <= MAX_LOGGED_LENGTH
                ? singleLine
                : singleLine.substring(0, MAX_LOGGED_LENGTH) + "...";
    }

    private static String normalizeBaseUrl(String baseUrl) {
        if (baseUrl == null) {
            return "";
        }

        String normalized = baseUrl.trim();
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }

        return normalized;
    }
}
