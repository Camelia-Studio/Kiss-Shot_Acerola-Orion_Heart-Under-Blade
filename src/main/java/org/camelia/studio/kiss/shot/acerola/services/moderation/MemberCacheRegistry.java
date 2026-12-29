package org.camelia.studio.kiss.shot.acerola.services.moderation;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.utils.MemberCachePolicy;
import org.camelia.studio.kiss.shot.acerola.models.ModuleStatus;
import org.camelia.studio.kiss.shot.acerola.models.ModuleType;
import org.camelia.studio.kiss.shot.acerola.services.configuration.ModuleConfigurationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Serveurs dont tous les membres doivent rester en mémoire. Discord ne dit pas ce qu'un membre avait avant un
 * changement : sans lui en cache, ni le changement de pseudo ni l'ajout d'un rôle ne sont signalés. Partout ailleurs,
 * seuls les membres en vocal et le propriétaire sont gardés.
 */
public final class MemberCacheRegistry {
    private static final Logger logger = LoggerFactory.getLogger(MemberCacheRegistry.class);
    private static final List<ModuleType> MODULES =
            List.of(ModuleType.MEMBER_AUDIT, ModuleType.AUTO_SANCTION_ROLE);
    private static final Set<String> FULL = ConcurrentHashMap.newKeySet();

    private MemberCacheRegistry() {
    }

    public static MemberCachePolicy policy() {
        return MemberCachePolicy.VOICE
                .or(MemberCachePolicy.OWNER)
                .or(member -> FULL.contains(member.getGuild().getId()));
    }

    /** Aligne le cache d'un serveur sur ses modules actifs. Sans réponse de l'API, rien ne change. */
    public static void refresh(Guild guild) {
        boolean needed = false;
        for (ModuleType module : MODULES) {
            var configuration = ModuleConfigurationService.getInstance().knownConfiguration(guild, module);
            if (configuration.isEmpty()) {
                return;
            }
            needed |= configuration.get().status() == ModuleStatus.ACTIVE;
        }
        if (needed) {
            FULL.add(guild.getId());
            if (!guild.isLoaded()) {
                guild.loadMembers()
                        .onSuccess(members -> logger.info(
                                "{} membres chargés pour le serveur {}", members.size(), guild.getId()))
                        .onError(error -> logger.warn(
                                "Chargement des membres impossible pour le serveur {}", guild.getId(), error));
            }
        } else if (FULL.remove(guild.getId())) {
            guild.pruneMemberCache();
        }
    }

    public static void forget(String guildId) {
        FULL.remove(guildId);
    }
}
