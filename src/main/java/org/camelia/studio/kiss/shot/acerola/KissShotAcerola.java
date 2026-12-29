package org.camelia.studio.kiss.shot.acerola;

import club.minnced.discord.jdave.interop.JDaveSessionFactory;
import net.dv8tion.jda.api.audio.AudioModuleConfig;
import org.camelia.studio.kiss.shot.acerola.api.ApiClient;
import org.camelia.studio.kiss.shot.acerola.api.ServerApi;
import org.camelia.studio.kiss.shot.acerola.listeners.bot.ReadyListener;
import org.camelia.studio.kiss.shot.acerola.managers.ListenerManager;
import org.camelia.studio.kiss.shot.acerola.services.HealthcheckScheduler;
import org.camelia.studio.kiss.shot.acerola.utils.Configuration;
import org.camelia.studio.kiss.shot.acerola.utils.OpusNativeLibraryLoader;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.utils.ChunkingFilter;
import net.dv8tion.jda.api.utils.cache.CacheFlag;
import org.camelia.studio.kiss.shot.acerola.managers.GuildContextEventManager;
import org.camelia.studio.kiss.shot.acerola.services.moderation.MemberCacheRegistry;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;

public class KissShotAcerola {
    private static JDA jda;
    private static final Logger logger = LoggerFactory.getLogger(KissShotAcerola.class);

    public static void main(String[] args) {
        try {
            Configuration.getInstance();
            OpusNativeLibraryLoader.preloadFromEnvironment();
            ApiClient.getInstance();
            ServerApi serverApi = new ServerApi(ApiClient.getInstance());
            Optional<HealthcheckScheduler> healthcheck = HealthcheckScheduler.fromUrl(
                    Configuration.getInstance().getDotenv().get("HEALTHCHECK_URL"), serverApi::isAvailable);

            // Seulement ce dont les modules ont besoin ; aucun chargement global des membres au démarrage.
            jda = JDABuilder.create(
                            Configuration.getInstance().getDotenv().get("BOT_TOKEN"),
                            GatewayIntent.GUILD_MEMBERS,
                            GatewayIntent.GUILD_MESSAGES,
                            GatewayIntent.MESSAGE_CONTENT,
                            GatewayIntent.GUILD_VOICE_STATES)
                    .disableCache(
                            CacheFlag.ACTIVITY,
                            CacheFlag.CLIENT_STATUS,
                            CacheFlag.ONLINE_STATUS,
                            CacheFlag.EMOJI,
                            CacheFlag.STICKER,
                            CacheFlag.SCHEDULED_EVENTS,
                            CacheFlag.SOUNDBOARD_SOUNDS)
                    .setMemberCachePolicy(MemberCacheRegistry.policy())
                    .setChunkingFilter(ChunkingFilter.NONE)
                    .setEventManager(new GuildContextEventManager())
                    .addEventListeners(new ReadyListener())
                    .setAudioModuleConfig(
                            new AudioModuleConfig()
                                    .withDaveSessionFactory(new JDaveSessionFactory()))
                    .build()
                    .awaitReady();

            new ListenerManager().registerListeners(jda);
            healthcheck.ifPresent(scheduler -> scheduler.start(jda));

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                healthcheck.ifPresent(HealthcheckScheduler::close);
                jda.shutdown();
            }));
        } catch (Exception e) {
            logger.error("Une erreur est survenue lors de l'exécution du bot : {}", e.getMessage());
            System.exit(1);
        }
    }

    public static JDA getJda() {
        return jda;
    }

}
