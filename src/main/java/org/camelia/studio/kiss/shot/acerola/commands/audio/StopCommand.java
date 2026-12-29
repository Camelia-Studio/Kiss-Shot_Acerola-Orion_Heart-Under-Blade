package org.camelia.studio.kiss.shot.acerola.commands.audio;

import org.camelia.studio.kiss.shot.acerola.audio.GuildMusicManager;
import org.camelia.studio.kiss.shot.acerola.audio.PlayerManager;
import org.camelia.studio.kiss.shot.acerola.interfaces.ISlashCommand;
import org.camelia.studio.kiss.shot.acerola.models.ModuleType;
import org.camelia.studio.kiss.shot.acerola.services.ServerLocales;
import org.camelia.studio.kiss.shot.acerola.services.recording.RecordingService;

import net.dv8tion.jda.api.entities.GuildVoiceState;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.managers.AudioManager;

import java.util.Optional;

public class StopCommand implements ISlashCommand {

    @Override
    public String getName() {
        return "stop";
    }

    @Override
    public String getDescription() {
        return "Permet de stopper la musique en cours";
    }

    @Override
    public Optional<ModuleType> requiredModule() {
        return Optional.of(ModuleType.MUSIC);
    }

    @Override
    public void execute(SlashCommandInteractionEvent event) {
        // Vérifier si l'utilisateur est dans un canal vocal
        GuildVoiceState voiceState = event.getMember().getVoiceState();
        if (!voiceState.inAudioChannel()) {
            event.reply(ServerLocales.text(event.getGuild(), "music.not-in-voice")).queue();
            return;
        }

        // Vérifier si le bot est dans le même canal vocal
        AudioManager audioManager = event.getGuild().getAudioManager();
        if (!audioManager.isConnected()) {
            event.reply(ServerLocales.text(event.getGuild(), "music.not-connected")).queue();
            return;
        }

        if (voiceState.getChannel() != audioManager.getConnectedChannel()) {
            event.reply(ServerLocales.text(event.getGuild(), "music.not-same-channel")).queue();
            return;
        }

        // Arrêter la musique
        GuildMusicManager musicManager = PlayerManager.getInstance().getMusicManager(event.getGuild());
        musicManager.audioPlayer.stopTrack();

        if (RecordingService.getInstance().hasActiveRecording(event.getGuild().getIdLong())) {
            event.reply(ServerLocales.text(event.getGuild(), "music.stopped-recording")).queue();
            return;
        }

        // Déconnecter le bot
        audioManager.closeAudioConnection();

        event.reply(ServerLocales.text(event.getGuild(), "music.stopped")).queue();
    }

}
