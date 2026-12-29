package org.camelia.studio.kiss.shot.acerola.commands.audio;

import net.dv8tion.jda.api.audio.hooks.ConnectionListener;
import net.dv8tion.jda.api.audio.hooks.ConnectionStatus;
import net.dv8tion.jda.api.entities.GuildVoiceState;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.managers.AudioManager;

import java.util.List;
import java.util.Optional;

import org.camelia.studio.kiss.shot.acerola.audio.PlayerManager;
import org.camelia.studio.kiss.shot.acerola.interfaces.ISlashCommand;
import org.camelia.studio.kiss.shot.acerola.models.ModuleType;
import org.camelia.studio.kiss.shot.acerola.services.ServerLocales;
import org.camelia.studio.kiss.shot.acerola.services.recording.RecordingService;
import org.camelia.studio.kiss.shot.acerola.utils.UrlSafetyValidator;

public class PlayCommand implements ISlashCommand {
    @Override
    public String getName() {
        return "play";
    }

    @Override
    public String getDescription() {
        return "Permet de lancer une musique en .mp3 dans un salon vocal";
    }

    @Override
    public List<OptionData> getOptions() {
        return List.of(
                new OptionData(OptionType.STRING, "url", "URL de la musique à jouer", true));
    }

    @Override
    public Optional<ModuleType> requiredModule() {
        return Optional.of(ModuleType.MUSIC);
    }

    @Override
    public void execute(SlashCommandInteractionEvent event) {
        event.deferReply().queue();
        String url = event.getOption("url").getAsString();

        if (!UrlSafetyValidator.isSafePublicUrl(url)) {
            event.getHook().editOriginal(ServerLocales.text(event.getGuild(), "music.url-refused")).queue();
            return;
        }

        Member member = event.getMember();
        GuildVoiceState voiceState = member.getVoiceState();

        if (!voiceState.inAudioChannel()) {
            event.getHook().editOriginal(ServerLocales.text(event.getGuild(), "music.not-in-voice"))
                    .queue();
            return;
        }

        if (!PlayerManager.getInstance().hasRoomFor(event.getGuild())) {
            event.getHook().editOriginal(ServerLocales.text(event.getGuild(), "music.too-many")).queue();
            return;
        }

        AudioManager audioManager = event.getGuild().getAudioManager();
        RecordingService recordingService = RecordingService.getInstance();

        if (recordingService.hasActiveRecording(event.getGuild().getIdLong())
                && !recordingService.isRecordingChannel(event.getGuild().getIdLong(), voiceState.getChannel().getIdLong())) {
            event.getHook().editOriginal(ServerLocales.text(event.getGuild(), "music.other-recording"))
                    .queue();
            return;
        }

        if (!audioManager.isConnected()) {
            audioManager.openAudioConnection(voiceState.getChannel());
            PlayerManager.getInstance().getMusicManager(event.getGuild()).audioPlayer.setVolume(25);
        } else if (member.getVoiceState().getChannel() != audioManager.getConnectedChannel()) {
            event.getHook().editOriginal(ServerLocales.text(event.getGuild(), "music.not-same-channel"))
                    .queue();
            return;
        }

        audioManager.setConnectionListener(new ConnectionListener() {
            @Override
            public void onStatusChange(ConnectionStatus status) {
                if (status == ConnectionStatus.CONNECTED) {
                    if (voiceState.getChannel().getType() == ChannelType.STAGE) {
                        voiceState.getChannel().asStageChannel().requestToSpeak().queue(speakSuccess -> {
                            audioManager.setConnectionListener(null);
                        }, error -> {
                            audioManager.setConnectionListener(null);
                        });
                    } else {
                        audioManager.setConnectionListener(null);
                    }
                }
            }
        });

        PlayerManager.getInstance().loadAndPlay(event.getChannel().asGuildMessageChannel(), url);
        event.getHook().editOriginal(ServerLocales.text(event.getGuild(), "music.loading")).queue();
    }
}
