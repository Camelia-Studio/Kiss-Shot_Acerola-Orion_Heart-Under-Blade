package org.camelia.studio.kiss.shot.acerola.services.saucy.sites;

import com.fasterxml.jackson.databind.ObjectMapper;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.utils.Messages;
import org.camelia.studio.kiss.shot.acerola.services.saucy.SaucyLinkCache;
import org.camelia.studio.kiss.shot.acerola.services.saucy.SaucyLinkEmbedConfig;
import org.camelia.studio.kiss.shot.acerola.services.saucy.SaucyMatch;
import org.camelia.studio.kiss.shot.acerola.services.saucy.SaucyProcessResponse;
import org.camelia.studio.kiss.shot.acerola.services.saucy.SaucySite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MisskeySite implements SaucySite {
    private static final Logger logger = LoggerFactory.getLogger(MisskeySite.class);
    private static final String ID = "misskey";
    private static final int MISSKEY_GREEN = 0x85B300;
    private static final int MAX_DESCRIPTION_LENGTH = 4_096;
    private static final String DESCRIPTION_TRUNCATION_SUFFIX = "...";
    // Les chevrons empêchent Discord d'afficher lui-même un aperçu, qui pourrait être sensible.
    private static final String INSTANCE_NOT_ALLOWED_KEY = "saucy.misskey.not-allowed";
    private static final String RESTRICTED_BY_USER_KEY = "saucy.misskey.restricted";

    private final MisskeyGateway gateway;
    private final List<String> allowedDomains;
    private final Pattern urlPattern;

    MisskeySite(MisskeyGateway gateway, SaucyLinkEmbedConfig config) {
        this.gateway = gateway;
        this.allowedDomains = normalizeDomains(config.misskeyDomains());
        this.urlPattern = urlPattern(allowedDomains);
    }

    public MisskeySite(SaucyLinkEmbedConfig config, SaucyLinkCache<String> cache) {
        this(new MisskeyClient(HttpClient.newHttpClient(), new ObjectMapper(), cache), config);
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public List<SaucyMatch> match(String content, int remainingSlots) {
        if (remainingSlots <= 0 || content == null || content.isBlank()) {
            return List.of();
        }

        List<SaucyMatch> matches = new ArrayList<>();
        Matcher matcher = urlPattern.matcher(content);
        while (matcher.find() && matches.size() < remainingSlots) {
            String scheme = matcher.group("scheme").toLowerCase(Locale.ROOT);
            String domain = matcher.group("domain").toLowerCase(Locale.ROOT);
            Map<String, String> groups = new LinkedHashMap<>();
            groups.put("baseUrl", scheme + "://" + domain);
            groups.put("id", matcher.group("id"));
            matches.add(new SaucyMatch(ID, matcher.group(), groups));
        }

        return matches;
    }

    @Override
    public CompletableFuture<Optional<SaucyProcessResponse>> process(SaucyMatch match) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return processSynchronously(match);
            } catch (MisskeyRestrictedByUserException restricted) {
                logger.info("Misskey note {} unavailable: {}", match.url(), restricted.getMessage());
                return Optional.of(notice(RESTRICTED_BY_USER_KEY));
            } catch (RuntimeException exception) {
                logger.warn("Failed to build Misskey preview for {}", match.url(), exception);
                return Optional.empty();
            }
        });
    }

    private Optional<SaucyProcessResponse> processSynchronously(SaucyMatch match) {
        String baseUrl = normalize(match.groups().get("baseUrl"));
        String id = normalize(match.groups().get("id"));
        if (baseUrl == null || id == null) {
            return Optional.empty();
        }

        Optional<MisskeyNote> note;
        try {
            note = gateway.getNote(baseUrl, id);
        } catch (MisskeyRestrictedByServerException restricted) {
            Optional<String> originalUrl = gateway.findOriginalUrl(baseUrl, id);
            if (originalUrl.isEmpty()) {
                logger.warn(
                        "Misskey note {} unavailable: {}, no original note found",
                        match.url(),
                        restricted.getMessage()
                );
                return Optional.empty();
            }

            Optional<SaucyMatch> original = allowedNote(originalUrl.get());
            if (original.isEmpty()) {
                return originalNotAllowed(match, originalUrl.get());
            }

            logger.info(
                    "Misskey note {} is restricted by its instance, using original {}",
                    match.url(),
                    original.get().url()
            );

            baseUrl = original.get().groups().get("baseUrl");
            id = original.get().groups().get("id");
            try {
                note = gateway.getNote(baseUrl, id);
            } catch (MisskeyRestrictedByServerException originalRestricted) {
                logger.warn(
                        "Misskey note {} unavailable: its original {} is restricted too: {}",
                        match.url(),
                        original.get().url(),
                        originalRestricted.getMessage()
                );
                return Optional.empty();
            }
        }
        if (note.isEmpty()) {
            return Optional.empty();
        }

        List<MisskeyFile> files = files(note.get());
        boolean sensitive = files.stream().anyMatch(MisskeyFile::isSensitive);
        List<String> imageUrls = files.stream()
                .filter(MisskeySite::isImageFile)
                .map(MisskeySite::imageUrl)
                .flatMap(Optional::stream)
                .toList();
        if (imageUrls.isEmpty()) {
            logger.info("Ignoring Misskey note {}: no usable image among {} file(s)", match.url(), files.size());
            return Optional.empty();
        }

        return Optional.of(new SaucyProcessResponse(
                null,
                embeds(note.get(), baseUrl, id, imageUrls),
                List.of(),
                sensitive
        ));
    }

    /**
     * Certaines instances réservent aux personnes connectées les notes venues d'autres serveurs. L'originale
     * est alors lue sur son instance, à condition que celle-ci soit configurée.
     */
    private Optional<SaucyMatch> allowedNote(String originalUrl) {
        return match(originalUrl, 1).stream()
                .filter(original -> originalUrl.startsWith(original.url()))
                .findFirst();
    }

    /**
     * Réponse sans aperçu : sans explication dans le salon, la personne croirait à une panne du bot.
     */
    private static SaucyProcessResponse notice(String key, Object... arguments) {
        return new SaucyProcessResponse(
                Messages.get(ServerLocale.FRENCH, key, arguments),
                List.of(),
                List.of(),
                false,
                new SaucyProcessResponse.Notice(key, List.of(arguments)));
    }

    private Optional<SaucyProcessResponse> originalNotAllowed(SaucyMatch match, String originalUrl) {
        String instance = normalizeDomain(originalUrl);
        if (allowedDomains.contains(instance)) {
            logger.warn("Misskey note {} unavailable: its original {} is not a note URL", match.url(), originalUrl);
            return Optional.empty();
        }

        logger.warn(
                "Misskey note {} unavailable: instance {} is not in SAUCY_MISSKEY_DOMAINS, original {} not read",
                match.url(),
                instance,
                originalUrl
        );
        return Optional.of(notice(INSTANCE_NOT_ALLOWED_KEY, instance, originalUrl));
    }

    private static List<MessageEmbed> embeds(
            MisskeyNote note,
            String baseUrl,
            String id,
            List<String> imageUrls
    ) {
        List<MessageEmbed> embeds = new ArrayList<>();
        for (int index = 0; index < imageUrls.size(); index++) {
            embeds.add(embed(note, baseUrl, id, imageUrls.get(index), index == 0));
        }

        return List.copyOf(embeds);
    }

    private static MessageEmbed embed(
            MisskeyNote note,
            String baseUrl,
            String id,
            String imageUrl,
            boolean includeMetadata
    ) {
        String noteUrl = baseUrl + "/notes/" + id;
        EmbedBuilder builder = new EmbedBuilder()
                .setColor(MISSKEY_GREEN)
                .setUrl(noteUrl)
                .setImage(imageUrl);

        if (!includeMetadata) {
            return builder.build();
        }

        builder.setFooter("Misskey");

        String description = description(note);
        if (!description.isBlank()) {
            builder.setDescription(description);
        }

        MisskeyUser user = note.user();
        if (user != null) {
            builder.setAuthor(authorName(user), noteUrl, validHttpUrlOrNull(user.avatarUrl()));
        }

        parseTimestamp(note.createdAt()).ifPresent(builder::setTimestamp);

        return builder.build();
    }

    private static String authorName(MisskeyUser user) {
        String name = normalize(user.name());
        String username = normalize(user.username());
        if (name != null && username != null) {
            return "%s (@%s)".formatted(name, username);
        }

        if (name != null) {
            return name;
        }

        if (username != null) {
            return "@" + username;
        }

        return "Misskey";
    }

    private static Optional<Instant> parseTimestamp(String createdAt) {
        try {
            String normalized = normalize(createdAt);
            return normalized == null ? Optional.empty() : Optional.of(Instant.parse(normalized));
        } catch (DateTimeParseException exception) {
            return Optional.empty();
        }
    }

    private static String description(MisskeyNote note) {
        String description = note.text() == null ? "" : note.text();
        if (description.length() <= MAX_DESCRIPTION_LENGTH) {
            return description;
        }

        return description.substring(0, MAX_DESCRIPTION_LENGTH - DESCRIPTION_TRUNCATION_SUFFIX.length())
                + DESCRIPTION_TRUNCATION_SUFFIX;
    }

    private static List<MisskeyFile> files(MisskeyNote note) {
        if (note.files() == null) {
            return List.of();
        }

        return note.files();
    }

    private static boolean isImageFile(MisskeyFile file) {
        return file.type() != null && file.type().toLowerCase(Locale.ROOT).startsWith("image/");
    }

    private static Optional<String> imageUrl(MisskeyFile file) {
        String url = validHttpUrlOrNull(file.url());
        if (url != null) {
            return Optional.of(url);
        }

        return Optional.ofNullable(validHttpUrlOrNull(file.thumbnailUrl()));
    }

    private static String validHttpUrlOrNull(String url) {
        return isHttpUrl(url) ? url : null;
    }

    private static boolean isHttpUrl(String url) {
        if (url == null || url.isBlank()) {
            return false;
        }

        try {
            URI uri = new URI(url);
            String scheme = uri.getScheme();
            return ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                    && uri.getHost() != null;
        } catch (URISyntaxException exception) {
            return false;
        }
    }

    private static List<String> normalizeDomains(List<String> domains) {
        List<String> configuredDomains = domains == null ? List.of() : domains;
        return configuredDomains.stream()
                .map(MisskeySite::normalizeDomain)
                .filter(domain -> !domain.isBlank())
                .distinct()
                .toList();
    }

    private static Pattern urlPattern(List<String> normalizedDomains) {
        if (normalizedDomains.isEmpty()) {
            return Pattern.compile("a^");
        }

        List<String> quotedDomains = normalizedDomains.stream().map(Pattern::quote).toList();
        return Pattern.compile(
                "(?i:(?<scheme>https?)://(?:www\\.)?(?<domain>" + String.join("|", quotedDomains) + "))/notes/" +
                        "(?<id>[0-9a-z]+)(?=$|[\\s<>)\\].,!?:;]|\\?)"
        );
    }

    private static String normalizeDomain(String domain) {
        if (domain == null) {
            return "";
        }

        String normalized = domain.trim().toLowerCase(Locale.ROOT);
        if (normalized.startsWith("https://")) {
            normalized = normalized.substring("https://".length());
        } else if (normalized.startsWith("http://")) {
            normalized = normalized.substring("http://".length());
        }

        int slash = normalized.indexOf('/');
        if (slash >= 0) {
            normalized = normalized.substring(0, slash);
        }

        if (normalized.startsWith("www.")) {
            normalized = normalized.substring("www.".length());
        }

        return normalized;
    }

    private static String normalize(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        return value.trim();
    }
}
