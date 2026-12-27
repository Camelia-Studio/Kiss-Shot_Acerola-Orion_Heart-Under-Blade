package org.camelia.studio.kiss.shot.acerola.services.configuration;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.SelfMember;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import org.camelia.studio.kiss.shot.acerola.models.ModuleResourcePurpose;
import org.camelia.studio.kiss.shot.acerola.models.ModuleSetting;
import org.camelia.studio.kiss.shot.acerola.models.ModuleStatus;
import org.camelia.studio.kiss.shot.acerola.models.ModuleType;
import org.camelia.studio.kiss.shot.acerola.services.moderation.ApiDefaults;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventSeriesValidationTest {
    private static final Set<Permission> VOICE = EnumSet.of(
            Permission.VIEW_CHANNEL, Permission.CREATE_SCHEDULED_EVENTS, Permission.VOICE_CONNECT);

    private final ModuleConfigurationValidator validator =
            new ModuleConfigurationValidator((guild, id) -> Optional.empty());

    @Test
    void everySettingIsOptional() {
        assertTrue(validator.validate(guild(null, VOICE), configuration(Map.of(), Map.of())).valid());
    }

    @Test
    void theBotMustBeAbleToCreateEvents() {
        assertEquals(
                "Le bot n'a pas la permission « Créer des événements »",
                reason(guild(null, Set.of()), configuration(Map.of(), Map.of())));
    }

    @Test
    void theVenueIsAnExistingVoiceOrStageChannel() {
        ModuleConfiguration configuration = configuration(Map.of(ModuleResourcePurpose.VENUE, Set.of("1")), Map.of());

        assertTrue(validator.validate(guild(ChannelType.VOICE, VOICE), configuration).valid());
        assertEquals("Le salon des séances n'existe plus", reason(guild(null, VOICE), configuration));
        assertEquals(
                "Le salon des séances doit être vocal ou de conférence",
                reason(guild(ChannelType.TEXT, VOICE), configuration));
    }

    @Test
    void aStageRequiresToBeItsModerator() {
        ModuleConfiguration configuration = configuration(Map.of(ModuleResourcePurpose.VENUE, Set.of("1")), Map.of());

        assertTrue(reason(guild(ChannelType.STAGE, VOICE), configuration).contains("modérateur de la conférence"));
        assertTrue(validator.validate(
                guild(ChannelType.STAGE, EnumSet.allOf(Permission.class)), configuration).valid());
    }

    @Test
    void theAnnouncementChannelAndRoleMustExist() {
        assertEquals("Le salon d'annonce n'existe plus", reason(
                guild(null, VOICE),
                configuration(Map.of(ModuleResourcePurpose.ANNOUNCEMENT, Set.of("1")), Map.of())));
        assertEquals("Le rôle à mentionner n'existe plus", reason(
                guild(null, VOICE),
                configuration(Map.of(), Map.of(ModuleResourcePurpose.TARGET, Set.of("absent")))));
        assertTrue(validator.validate(
                guild(null, VOICE),
                configuration(Map.of(), Map.of(ModuleResourcePurpose.TARGET, Set.of("role")))).valid());
    }

    @Test
    void anUnreadableSettingSuspendsTheModuleWithAReason() {
        assertEquals("Le fuseau horaire est inconnu du bot", reason(
                guild(null, VOICE),
                configuration(Map.of(), Map.of())
                        .withSettings(Map.of(ModuleSetting.EVENT_SERIES_TIMEZONE, "Mars/Olympus"))));
    }

    private String reason(Guild guild, ModuleConfiguration configuration) {
        return validator.validate(guild, configuration).reason();
    }

    private static ModuleConfiguration configuration(
            Map<ModuleResourcePurpose, Set<String>> channels,
            Map<ModuleResourcePurpose, Set<String>> roles
    ) {
        return new ModuleConfiguration(
                ModuleType.EVENT_SERIES,
                ModuleStatus.DISABLED,
                null,
                null,
                roles,
                channels,
                ApiDefaults.settings(ModuleType.EVENT_SERIES));
    }

    /**
     * @param channelType type du salon « 1 », ou {@code null} s'il n'existe pas
     */
    private static Guild guild(ChannelType channelType, Set<Permission> granted) {
        GuildChannel channel = proxy(GuildChannel.class, Map.of("getType", Optional.ofNullable(channelType)));
        Role role = proxy(Role.class, Map.of());
        SelfMember self = (SelfMember) Proxy.newProxyInstance(
                SelfMember.class.getClassLoader(),
                new Class<?>[]{SelfMember.class},
                (instance, method, arguments) -> method.getName().equals("hasPermission")
                        ? granted.containsAll(Arrays.asList((Permission[]) arguments[arguments.length - 1]))
                        : null);
        return (Guild) Proxy.newProxyInstance(
                Guild.class.getClassLoader(),
                new Class<?>[]{Guild.class},
                (instance, method, arguments) -> switch (method.getName()) {
                    case "getSelfMember" -> self;
                    case "getGuildChannelById" -> channelType == null ? null : channel;
                    case "getRoleById" -> "role".equals(arguments[0]) ? role : null;
                    default -> null;
                });
    }

    private static <T> T proxy(Class<T> type, Map<String, Optional<?>> values) {
        return type.cast(Proxy.newProxyInstance(
                type.getClassLoader(),
                new Class<?>[]{type},
                (instance, method, arguments) -> values.getOrDefault(method.getName(), Optional.empty()).orElse(null)));
    }
}
