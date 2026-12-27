package org.camelia.studio.kiss.shot.acerola.commands.configuration;

import net.dv8tion.jda.api.Permission;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OnboardingCommandPermissionTest {
    @Test
    void onboardingRequiresManageServerAndNoModule() {
        OnboardingCommand command = new OnboardingCommand();

        assertEquals(Set.of(Permission.MANAGE_SERVER), command.requiredPermissions());
        assertEquals(Permission.MANAGE_SERVER.getRawValue(), command.defaultPermissions().getPermissionsRaw());
        assertEquals(Optional.empty(), command.requiredModule());
    }
}
