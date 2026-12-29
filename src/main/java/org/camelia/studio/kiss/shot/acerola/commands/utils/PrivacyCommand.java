package org.camelia.studio.kiss.shot.acerola.commands.utils;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import org.camelia.studio.kiss.shot.acerola.interfaces.ISlashCommand;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.services.DiscordServerService;
import org.camelia.studio.kiss.shot.acerola.services.ServerLocales;
import org.camelia.studio.kiss.shot.acerola.services.privacy.PrivacyMessage;
import org.camelia.studio.kiss.shot.acerola.services.recording.RecordingConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.OptionalInt;

public class PrivacyCommand implements ISlashCommand {
    private static final Logger logger = LoggerFactory.getLogger(PrivacyCommand.class);

    @Override
    public String getName() {
        return "privacy";
    }

    @Override
    public String getDescription() {
        return "Explique les données gardées par le bot";
    }

    @Override
    public void execute(SlashCommandInteractionEvent event) {
        Guild guild = event.getGuild();
        event.deferReply(true).queue(hook -> {
            ServerLocale locale = ServerLocales.of(guild);
            hook.editOriginalEmbeds(PrivacyMessage.build(
                    locale,
                    retentionDays(),
                    RecordingConfig.fromEnv().failedRetention().toHours())).queue();
        });
    }

    private static OptionalInt retentionDays() {
        try {
            return OptionalInt.of(DiscordServerService.getInstance().retentionDays());
        } catch (RuntimeException exception) {
            logger.warn("Durée de conservation indisponible", exception);
            return OptionalInt.empty();
        }
    }
}
