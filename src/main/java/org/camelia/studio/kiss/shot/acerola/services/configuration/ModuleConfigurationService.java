package org.camelia.studio.kiss.shot.acerola.services.configuration;

import net.dv8tion.jda.api.entities.Guild;
import org.camelia.studio.kiss.shot.acerola.api.ApiClient;
import org.camelia.studio.kiss.shot.acerola.api.ApiException;
import org.camelia.studio.kiss.shot.acerola.api.ModuleApi;
import org.camelia.studio.kiss.shot.acerola.api.ServerApi;
import org.camelia.studio.kiss.shot.acerola.models.ModuleStatus;
import org.camelia.studio.kiss.shot.acerola.models.ModuleResourcePurpose;
import org.camelia.studio.kiss.shot.acerola.models.ModuleType;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.services.ServerLocales;
import org.camelia.studio.kiss.shot.acerola.utils.Messages;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

public class ModuleConfigurationService {
    private static final Logger logger = LoggerFactory.getLogger(ModuleConfigurationService.class);
    private static final String SYSTEM_ACTOR = "SYSTEM_VALIDATION";
    /**
     * Durée courte : une modification faite depuis le backoffice doit rester visible rapidement.
     */
    private static final Duration CACHE_TTL = Duration.ofSeconds(30);
    /** Après un échec de l'API, ne pas la solliciter à chaque événement : chaque appel peut attendre 15 s. */
    private static final Duration OUTAGE_PAUSE = Duration.ofSeconds(10);
    /**
     * Modules sans sanction ni écriture dans l'API : pendant une panne, ils continuent avec la dernière
     * configuration connue. Les autres sont suspendus.
     */
    private static final Set<ModuleType> SAFE_DURING_OUTAGE = Set.of(
            ModuleType.AUTO_ROLE,
            ModuleType.MUSIC,
            ModuleType.VOICE_RECORDING,
            ModuleType.BOT_MESSAGES,
            ModuleType.LINK_ENRICHMENT,
            ModuleType.INTEGRATION_REMOVAL,
            ModuleType.MEMBER_AUDIT,
            ModuleType.EVENT_SERIES);
    private static ModuleConfigurationService instance;

    private final ModuleApi moduleApi;
    private final ServerApi serverApi;
    private final ModuleConfigurationValidator validator;
    private final Clock clock;
    private final Function<Guild, ServerLocale> locales;
    private final Map<CacheKey, CachedConfiguration> cache = new ConcurrentHashMap<>();
    private volatile Instant outageUntil = Instant.MIN;

    public static synchronized ModuleConfigurationService getInstance() {
        if (instance == null) {
            ApiClient client = ApiClient.getInstance();
            instance = new ModuleConfigurationService(
                    new ModuleApi(client),
                    new ServerApi(client),
                    new ModuleConfigurationValidator(),
                    Clock.systemUTC(),
                    ServerLocales::of);
        }
        return instance;
    }

    ModuleConfigurationService(
            ModuleApi moduleApi,
            ServerApi serverApi,
            ModuleConfigurationValidator validator,
            Clock clock
    ) {
        this(moduleApi, serverApi, validator, clock, guild -> ServerLocale.FRENCH);
    }

    private ModuleConfigurationService(
            ModuleApi moduleApi,
            ServerApi serverApi,
            ModuleConfigurationValidator validator,
            Clock clock,
            Function<Guild, ServerLocale> locales
    ) {
        this.moduleApi = moduleApi;
        this.serverApi = serverApi;
        this.validator = validator;
        this.clock = clock;
        this.locales = locales;
    }

    public ModuleAccessResult checkAccess(Guild guild, ModuleType module) {
        Optional<ModuleConfiguration> resolved = resolve(guild, module);
        if (resolved.isEmpty()) {
            return ModuleAccessResult.denied(text(guild, "config.access.unavailable"), null);
        }

        ModuleConfiguration configuration = resolved.get();
        return switch (configuration.status()) {
            case ACTIVE -> ModuleAccessResult.allowed(configuration);
            case DISABLED -> ModuleAccessResult.denied(text(guild, "config.access.disabled"), configuration);
            case SUSPENDED -> ModuleAccessResult.denied(
                    text(guild, "config.access.suspended", configuration.suspensionReason()),
                    configuration);
        };
    }

    /** Sans passer par {@link #checkAccess} : les événements d'un module inactif n'ont aucun texte à rédiger. */
    public Optional<ModuleConfiguration> activeConfiguration(Guild guild, ModuleType module) {
        return resolve(guild, module).filter(configuration -> configuration.status() == ModuleStatus.ACTIVE);
    }

    /**
     * Comme {@link #activeConfiguration}, quel que soit l'état du module. Vide : on ne sait pas.
     */
    public Optional<ModuleConfiguration> knownConfiguration(Guild guild, ModuleType module) {
        return resolve(guild, module);
    }

    private String text(Guild guild, String key, Object... arguments) {
        return Messages.get(locales.apply(guild), key, arguments);
    }

    public synchronized List<ModuleConfiguration> list(Guild guild) {
        List<ModuleConfiguration> configurations = moduleApi.findAll(guild.getId());
        List<ModuleConfiguration> resolved = new ArrayList<>();
        for (ModuleConfiguration configuration : configurations) {
            ModuleConfiguration validated = validateActive(guild, configuration);
            putInCache(guild.getId(), validated);
            resolved.add(validated);
        }
        resolved.sort(Comparator.comparing(configuration -> configuration.module().ordinal()));
        return List.copyOf(resolved);
    }

    public synchronized Optional<ModuleConfiguration> find(Guild guild, ModuleType module) {
        return loadFresh(guild, module);
    }

    public synchronized ConfigurationOperationResult activate(
            Guild guild,
            ModuleType module,
            String actorId
    ) {
        return activate(guild, module, actorId, ModuleConfigurationSettings.empty());
    }

    public synchronized ConfigurationOperationResult activate(
            Guild guild,
            ModuleType module,
            String actorId,
            ModuleConfigurationSettings settings
    ) {
        ModuleConfiguration current = loadFresh(guild, module).orElse(null);
        if (current == null) {
            return ConfigurationOperationResult.failure(text(guild, "config.not-found"));
        }

        ModuleConfiguration candidate = settings.applyTo(current);

        ModuleValidationResult validation = validator.validate(guild, candidate);
        if (!validation.valid()) {
            return ConfigurationOperationResult.failure(
                    text(guild, "config.activation-refused", validation.reason()));
        }

        ModuleConfiguration active;
        try {
            active = moduleApi.configure(guild.getId(), module, settings, ModuleStatus.ACTIVE, null, actorId);
        } catch (ApiException exception) {
            return rejected(guild, "config.activation-rejected", exception);
        }
        if (sharedConfigurationChanged(current, candidate)) {
            evictGuild(guild.getId());
        }
        putInCache(guild.getId(), active);
        return ConfigurationOperationResult.success(text(guild, "config.activated"));
    }

    public synchronized ConfigurationOperationResult configure(
            Guild guild,
            ModuleType module,
            String actorId,
            ModuleConfigurationSettings settings
    ) {
        ModuleConfiguration current = loadFresh(guild, module).orElse(null);
        if (current == null) {
            return ConfigurationOperationResult.failure(text(guild, "config.not-found"));
        }

        ModuleConfiguration candidate = settings.applyTo(current);
        ModuleStatus status = null;
        String suspensionReason = null;
        ModuleValidationResult validation = validator.validate(guild, candidate);
        boolean suspendedByChange = false;
        if (current.status() == ModuleStatus.ACTIVE && !validation.valid()) {
            status = ModuleStatus.SUSPENDED;
            suspensionReason = validation.reason();
            suspendedByChange = true;
        }

        ModuleConfiguration configured;
        try {
            configured = moduleApi.configure(guild.getId(), module, settings, status, suspensionReason, actorId);
        } catch (ApiException exception) {
            return rejected(guild, "config.configuration-rejected", exception);
        }
        if (sharedConfigurationChanged(current, candidate)) {
            evictGuild(guild.getId());
        }
        putInCache(guild.getId(), configured);

        if (suspendedByChange) {
            return ConfigurationOperationResult.success(
                    text(guild, "config.saved-suspended", configured.suspensionReason()));
        }
        return switch (configured.status()) {
            case ACTIVE -> ConfigurationOperationResult.success(text(guild, "config.saved-active"));
            case DISABLED -> ConfigurationOperationResult.success(text(guild, "config.saved-disabled"));
            case SUSPENDED -> ConfigurationOperationResult.success(
                    text(guild, "config.saved-still-suspended", configured.suspensionReason()));
        };
    }

    public synchronized ConfigurationOperationResult disable(
            Guild guild,
            ModuleType module,
            String actorId
    ) {
        if (loadFresh(guild, module).isEmpty()) {
            return ConfigurationOperationResult.failure(text(guild, "config.not-found"));
        }
        ModuleConfiguration disabled = moduleApi.changeStatus(
                guild.getId(), module, ModuleStatus.DISABLED, null, actorId);
        putInCache(guild.getId(), disabled);
        return ConfigurationOperationResult.success(text(guild, "config.disabled-done"));
    }

    public synchronized ConfigurationOperationResult revalidate(
            Guild guild,
            ModuleType module,
            String actorId
    ) {
        ModuleConfiguration current = loadFresh(guild, module).orElse(null);
        if (current == null) {
            return ConfigurationOperationResult.failure(text(guild, "config.not-found"));
        }
        if (current.status() == ModuleStatus.DISABLED) {
            return ConfigurationOperationResult.failure(text(guild, "config.disabled-use-activate"));
        }

        ModuleValidationResult validation = validator.validate(guild, current);
        if (!validation.valid()) {
            current = moduleApi.changeStatus(
                    guild.getId(), module, ModuleStatus.SUSPENDED, validation.reason(), SYSTEM_ACTOR);
            putInCache(guild.getId(), current);
            return ConfigurationOperationResult.failure(
                    text(guild, "config.revalidation-failed", validation.reason()));
        }

        ModuleConfiguration active;
        try {
            active = moduleApi.changeStatus(guild.getId(), module, ModuleStatus.ACTIVE, null, actorId);
        } catch (ApiException exception) {
            return rejected(guild, "config.revalidation-rejected", exception);
        }
        putInCache(guild.getId(), active);
        return ConfigurationOperationResult.success(text(guild, "config.valid-active"));
    }

    public synchronized ConfigurationOperationResult setLogChannel(
            Guild guild,
            String channelId,
            String actorId
    ) {
        ModuleValidationResult validation = validator.validateLogChannel(guild, channelId);
        if (!validation.valid()) {
            return ConfigurationOperationResult.failure(validation.reason() + ".");
        }

        try {
            serverApi.setLogChannel(guild.getId(), channelId, actorId);
        } catch (ApiException exception) {
            return rejected(guild, null, exception);
        }
        evictGuild(guild.getId());
        list(guild);
        return ConfigurationOperationResult.success(
                text(guild, channelId == null ? "config.log-removed" : "config.log-updated"));
    }

    /**
     * Salons de logs configurés sur le serveur (celui du serveur et ceux des modules), sans revalider les modules.
     */
    public Set<String> logChannelIds(Guild guild) {
        Set<String> ids = new HashSet<>();
        for (ModuleConfiguration configuration : moduleApi.findAll(guild.getId())) {
            if (configuration.logChannelId() != null && !configuration.logChannelId().isBlank()) {
                ids.add(configuration.logChannelId());
            }
            ids.addAll(configuration.channels(ModuleResourcePurpose.LOG));
        }
        return ids;
    }

    public synchronized void evictGuild(String guildId) {
        cache.keySet().removeIf(key -> key.guildId().equals(guildId));
    }

    /**
     * Volontairement sans verrou : les listeners l'appellent à chaque événement, et un appel HTTP lent ou en
     * timeout ne doit pas bloquer les autres serveurs. Deux lectures simultanées d'une entrée expirée sont
     * inoffensives (GET idempotent).
     */
    private Optional<ModuleConfiguration> resolve(Guild guild, ModuleType module) {
        try {
            boolean outage = outageUntil.isAfter(Instant.now(clock));
            if (outage && !SAFE_DURING_OUTAGE.contains(module)) {
                return Optional.empty();
            }
            ModuleConfiguration configuration = cached(guild.getId(), module);
            if (configuration == null) {
                if (outage) {
                    return lastKnown(guild.getId(), module);
                }
                try {
                    configuration = loadFresh(guild, module).orElse(null);
                } catch (ApiException exception) {
                    if (!unavailable(exception)) {
                        throw exception;
                    }
                    outageUntil = Instant.now(clock).plus(OUTAGE_PAUSE);
                    logger.warn(
                            "API indisponible : module {} du serveur {} sur sa dernière configuration connue, "
                                    + "sanctions et écritures suspendues ({})",
                            module,
                            guild.getId(),
                            exception.getMessage());
                    return lastKnown(guild.getId(), module);
                }
            }
            if (configuration == null) {
                return Optional.empty();
            }

            ModuleConfiguration validated = validateActive(guild, configuration);
            // Une configuration déjà en cache garde son échéance : l'activité du serveur ne doit pas la figer.
            if (validated != configuration) {
                putInCache(guild.getId(), validated);
            }
            return Optional.of(validated);
        } catch (RuntimeException exception) {
            logger.error(
                    "Impossible de résoudre la configuration du module {} pour le serveur {}",
                    module,
                    guild.getId(),
                    exception);
            return Optional.empty();
        }
    }

    /** Réseau coupé ou API en erreur, base de données comprise. Un refus (4xx) n'est pas une panne. */
    private static boolean unavailable(ApiException exception) {
        return exception.status() == ApiException.UNREACHABLE || exception.status() >= 500;
    }

    private Optional<ModuleConfiguration> lastKnown(String guildId, ModuleType module) {
        if (!SAFE_DURING_OUTAGE.contains(module)) {
            return Optional.empty();
        }
        return Optional.ofNullable(cache.get(new CacheKey(guildId, module)))
                .map(CachedConfiguration::configuration);
    }

    private Optional<ModuleConfiguration> loadFresh(Guild guild, ModuleType module) {
        Optional<ModuleConfiguration> configuration = moduleApi.find(guild.getId(), module);
        configuration.ifPresent(value -> putInCache(guild.getId(), value));
        return configuration;
    }

    private ModuleConfiguration validateActive(Guild guild, ModuleConfiguration configuration) {
        if (configuration.status() != ModuleStatus.ACTIVE) {
            return configuration;
        }

        ModuleValidationResult validation = validator.validate(guild, configuration);
        if (validation.valid()) {
            return configuration;
        }

        logger.warn(
                "Suspension du module {} pour le serveur {} : {}",
                configuration.module(),
                guild.getId(),
                validation.reason());
        return moduleApi.changeStatus(
                guild.getId(),
                configuration.module(),
                ModuleStatus.SUSPENDED,
                validation.reason(),
                SYSTEM_ACTOR);
    }

    /**
     * Une requête refusée par l'API (422) devient un échec présentable à l'administrateur ;
     * toute autre erreur reste une indisponibilité et remonte.
     */
    private ConfigurationOperationResult rejected(Guild guild, String key, ApiException exception) {
        if (!exception.isInvalidRequest()) {
            throw exception;
        }
        return ConfigurationOperationResult.failure(
                key == null ? exception.describe() : text(guild, key, exception.describe()));
    }

    private ModuleConfiguration cached(String guildId, ModuleType module) {
        CacheKey key = new CacheKey(guildId, module);
        CachedConfiguration entry = cache.get(key);
        if (entry == null) {
            return null;
        }
        // Une entrée périmée reste en mémoire : elle sert de repli pendant une panne.
        if (!entry.expiresAt().isAfter(Instant.now(clock))) {
            return null;
        }
        return entry.configuration();
    }

    private void putInCache(String guildId, ModuleConfiguration configuration) {
        cache.put(
                new CacheKey(guildId, configuration.module()),
                new CachedConfiguration(configuration, Instant.now(clock).plus(CACHE_TTL)));
    }

    private boolean sharedConfigurationChanged(
            ModuleConfiguration current,
            ModuleConfiguration candidate
    ) {
        return !Objects.equals(current.logChannelId(), candidate.logChannelId())
                || !Objects.equals(
                current.roles(ModuleResourcePurpose.PROTECTED),
                candidate.roles(ModuleResourcePurpose.PROTECTED));
    }

    private record CacheKey(String guildId, ModuleType module) {
    }

    private record CachedConfiguration(ModuleConfiguration configuration, Instant expiresAt) {
    }
}
