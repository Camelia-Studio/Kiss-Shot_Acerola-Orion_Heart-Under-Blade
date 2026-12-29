package org.camelia.studio.kiss.shot.acerola.managers;

import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.localization.LocalizationFunction;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.utils.Messages;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

class CommandTranslationTest {
    @Test
    void everyCommandTextIsTranslated() {
        LocalizationFunction translations = CommandManager.localization();
        List<String> missing = new ArrayList<>();
        LocalizationFunction checked = key -> {
            Map<?, String> found = translations.apply(key);
            // Les noms restent identiques d'une langue à l'autre : seuls descriptions et choix sont exigés.
            boolean text = key.endsWith(".description") || (key.contains(".choices.") && key.endsWith(".name"));
            if (text && found.isEmpty()) {
                missing.add(key);
            }
            return translations.apply(key);
        };

        new CommandManager().commands().forEach(command -> Commands
                .slash(command.getName(), command.getDescription())
                .addOptions(command.getOptions())
                .addSubcommands(command.getSubcommands())
                .setLocalizationFunction(checked)
                .toData());

        assertEquals(List.of(), missing.stream().sorted().distinct().toList());
    }

    @Test
    void everyCommandHasAHelpLine() {
        new CommandManager().commands().forEach(command -> {
            for (ServerLocale locale : ServerLocale.values()) {
                assertDoesNotThrow(() -> Messages.get(locale, "help.command." + command.getName()));
            }
        });
    }
}
