package org.camelia.studio.kiss.shot.acerola.commands.audio;

import java.util.List;
import java.util.Optional;

import org.camelia.studio.kiss.shot.acerola.audio.GuildMusicManager;
import org.camelia.studio.kiss.shot.acerola.audio.PlayerManager;
import org.camelia.studio.kiss.shot.acerola.interfaces.ISlashCommand;
import org.camelia.studio.kiss.shot.acerola.models.ModuleType;
import org.camelia.studio.kiss.shot.acerola.services.ServerLocales;

import net.dv8tion.jda.api.entities.GuildVoiceState;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.managers.AudioManager;

public class SkipCommand implements ISlashCommand {

    @Override
    public String getName() {
        return "skip";
    }

    @Override
    public String getDescription() {
        return "Permet de passer à la musique suivante";
    }

    private static final int MAX_SKIP_AMOUNT = 1000;

    @Override
    public List<OptionData> getOptions() {
        return List.of(
                new OptionData(OptionType.INTEGER, "tracknumber", "Nombre de musique à passer")
                        .setRequired(false)
                        .setMinValue(1)
                        .setMaxValue(MAX_SKIP_AMOUNT));
    }

    @Override
    public Optional<ModuleType> requiredModule() {
        return Optional.of(ModuleType.MUSIC);
    }

    @Override
    public void execute(SlashCommandInteractionEvent event) {
        event.deferReply().queue();
        OptionMapping option = event.getOption("tracknumber");
        int skipAmount = 1;

        if (option != null) {
            skipAmount = (int) option.getAsInt();
        }

        // Vérifier si l'utilisateur est dans un canal vocal
        GuildVoiceState voiceState = event.getMember().getVoiceState();
        if (!voiceState.inAudioChannel()) {
            event.getHook().editOriginal(ServerLocales.text(event.getGuild(), "music.not-in-voice")).queue();
            return;
        }

        // Vérifier si le bot est dans le même canal vocal
        AudioManager audioManager = event.getGuild().getAudioManager();
        if (!audioManager.isConnected()) {
            event.getHook().editOriginal(ServerLocales.text(event.getGuild(), "music.not-connected")).queue();
            return;
        }

        if (voiceState.getChannel() != audioManager.getConnectedChannel()) {
            event.getHook().editOriginal(ServerLocales.text(event.getGuild(), "music.not-same-channel")).queue();
            return;
        }

        // On passe aux musiques suivantes
        GuildMusicManager musicManager = PlayerManager.getInstance().getMusicManager(event.getGuild());
        musicManager.scheduler.nextTrack(skipAmount);

        event.getHook().editOriginal(ServerLocales.text(event.getGuild(), "music.skipped", skipAmount)).queue();
    }

}
