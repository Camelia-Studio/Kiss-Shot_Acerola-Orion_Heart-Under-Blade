package org.camelia.studio.kiss.shot.acerola.services.onboarding;

import net.dv8tion.jda.api.Permission;
import org.camelia.studio.kiss.shot.acerola.models.ModuleType;

import java.util.List;
import java.util.function.Predicate;

/**
 * Permissions du bot utiles à un module, avant toute configuration.
 * La validation exacte (salons, rôles, action choisie) reste faite à l'activation.
 *
 * @param required indispensables au module
 * @param byAction nécessaires seulement selon la sanction choisie
 */
public record ModulePermissions(List<Permission> required, List<Permission> byAction) {
    private static final List<Permission> SANCTIONS = List.of(
            Permission.MODERATE_MEMBERS,
            Permission.KICK_MEMBERS,
            Permission.BAN_MEMBERS);
    // Permissions exigées dans le salon de logs.
    private static final List<Permission> LOGS = List.of(
            Permission.VIEW_CHANNEL,
            Permission.MESSAGE_SEND,
            Permission.MESSAGE_EMBED_LINKS);

    public static ModulePermissions of(ModuleType module) {
        return switch (module) {
            case WARNINGS -> requiring();
            case AUTO_ROLE -> requiring(Permission.MANAGE_ROLES);
            case MUSIC -> requiring(Permission.VOICE_CONNECT, Permission.VOICE_SPEAK);
            case VOICE_RECORDING -> requiring(Permission.VOICE_CONNECT);
            case BOT_MESSAGES -> requiring(
                    Permission.VIEW_CHANNEL,
                    Permission.MESSAGE_SEND,
                    Permission.MESSAGE_HISTORY);
            case LINK_ENRICHMENT -> requiring(
                    Permission.VIEW_CHANNEL,
                    Permission.MESSAGE_SEND,
                    Permission.MESSAGE_EMBED_LINKS,
                    Permission.MESSAGE_ATTACH_FILES);
            case INTEGRATION_REMOVAL -> requiring(Permission.VIEW_CHANNEL, Permission.MESSAGE_MANAGE);
            case ANTI_RAID, AUTO_SANCTION_CHANNEL, AUTO_SANCTION_ROLE -> new ModulePermissions(LOGS, SANCTIONS);
            case MEMBER_AUDIT -> new ModulePermissions(LOGS, List.of());
            case EVENT_SERIES -> requiring(Permission.CREATE_SCHEDULED_EVENTS);
        };
    }

    /**
     * Ne garde que les permissions que le bot n'a pas.
     */
    public ModulePermissions missing(Predicate<Permission> granted) {
        return new ModulePermissions(
                required.stream().filter(granted.negate()).toList(),
                byAction.stream().filter(granted.negate()).toList());
    }

    private static ModulePermissions requiring(Permission... permissions) {
        return new ModulePermissions(List.of(permissions), List.of());
    }
}
