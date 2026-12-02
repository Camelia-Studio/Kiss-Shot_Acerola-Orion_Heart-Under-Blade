package org.camelia.studio.kiss.shot.acerola.commands.configuration;

import net.dv8tion.jda.api.Permission;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ConfigCommandPermissionTest {
    @Test
    void configRequiresManageServer() {
        ConfigCommand command = new ConfigCommand();

        assertEquals(Set.of(Permission.MANAGE_SERVER), command.requiredPermissions());
        assertEquals(Permission.MANAGE_SERVER.getRawValue(), command.defaultPermissions().getPermissionsRaw());
    }
}
