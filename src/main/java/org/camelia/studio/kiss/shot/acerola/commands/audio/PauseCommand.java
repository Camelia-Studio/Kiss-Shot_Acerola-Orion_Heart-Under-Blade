package org.camelia.studio.kiss.shot.acerola.commands.audio;

import net.dv8tion.jda.api.entities.GuildVoiceState;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.managers.AudioManager;

import org.camelia.studio.kiss.shot.acerola.audio.GuildMusicManager;
import org.camelia.studio.kiss.shot.acerola.audio.PlayerManager;
import org.camelia.studio.kiss.shot.acerola.interfaces.ISlashCommand;
import org.camelia.studio.kiss.shot.acerola.models.ModuleType;
import org.camelia.studio.kiss.shot.acerola.services.ServerLocales;

import java.util.Optional;

public class PauseCommand implements ISlashCommand {
    @Override
    public String getName() {
        return "pause";
    }

    @Override
    public String getDescription() {
        return "Permet de mettre en pause la musique en cours de lecture";
    }

    @Override
    public Optional<ModuleType> requiredModule() {
        return Optional.of(ModuleType.MUSIC);
    }

    @Override
    public void execute(SlashCommandInteractionEvent event) {
        event.deferReply().queue();
        Member member = event.getMember();
        GuildVoiceState voiceState = member.getVoiceState();

        if (!voiceState.inAudioChannel()) {
            event.getHook().editOriginal(ServerLocales.text(event.getGuild(), "music.not-in-voice"))
                    .queue();
            return;
        }

        AudioManager audioManager = event.getGuild().getAudioManager();
        if (!audioManager.isConnected()) {
            event.getHook().editOriginal(ServerLocales.text(event.getGuild(), "music.not-connected")).queue();
            return;
        }

        if (member.getVoiceState().getChannel() != audioManager.getConnectedChannel()) {
            event.getHook().editOriginal(ServerLocales.text(event.getGuild(), "music.not-same-channel"))
                .queue();
            return;
        }

        GuildMusicManager musicManager = PlayerManager.getInstance().getMusicManager(event.getGuild());

        boolean isPaused = musicManager.audioPlayer.isPaused();

        musicManager.audioPlayer.setPaused(!isPaused);

        if (isPaused) {
            event.getHook().editOriginal(ServerLocales.text(event.getGuild(), "music.resumed")).queue();
            return;
        }

        event.getHook().editOriginal(ServerLocales.text(event.getGuild(), "music.paused")).queue();
    }
}
