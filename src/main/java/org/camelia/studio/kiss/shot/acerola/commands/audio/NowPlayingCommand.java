package org.camelia.studio.kiss.shot.acerola.commands.audio;

import org.camelia.studio.kiss.shot.acerola.audio.GuildMusicManager;
import org.camelia.studio.kiss.shot.acerola.audio.PlayerManager;
import org.camelia.studio.kiss.shot.acerola.interfaces.ISlashCommand;
import org.camelia.studio.kiss.shot.acerola.models.ModuleType;
import org.camelia.studio.kiss.shot.acerola.services.ServerLocales;

import com.sedmelluq.discord.lavaplayer.track.AudioTrack;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.managers.AudioManager;

import java.awt.Color;
import java.util.Optional;

public class NowPlayingCommand implements ISlashCommand {
    @Override
    public String getName() {
        return "nowplaying";
    }

    @Override
    public String getDescription() {
        return "Permet de voir la musique en cours de lecture";
    }

    @Override
    public Optional<ModuleType> requiredModule() {
        return Optional.of(ModuleType.MUSIC);
    }

    @Override
    public void execute(SlashCommandInteractionEvent event) {
        event.deferReply().queue();

        AudioManager audioManager = event.getGuild().getAudioManager();
        if (!audioManager.isConnected()) {
            event.getHook().editOriginal(ServerLocales.text(event.getGuild(), "music.not-connected")).queue();
            return;
        }

        GuildMusicManager musicManager = PlayerManager.getInstance().getMusicManager(event.getGuild());
        AudioTrack playingTrack = musicManager.audioPlayer.getPlayingTrack();

        if (playingTrack == null) {
            event.getHook().editOriginal(ServerLocales.text(event.getGuild(), "music.empty")).queue();
            return;
        }

        EmbedBuilder embed = new EmbedBuilder();
        embed.setTitle(ServerLocales.text(event.getGuild(), "music.now.title"));
        embed.setColor(Color.ORANGE);
        embed.addField(ServerLocales.text(event.getGuild(), "music.now.track"), playingTrack.getInfo().title, false);
        embed.addField(ServerLocales.text(event.getGuild(), "music.now.duration"), formatTime(playingTrack.getDuration()), false);
        embed.addField(ServerLocales.text(event.getGuild(), "music.now.author"), playingTrack.getInfo().author, false);
        embed.addField(ServerLocales.text(event.getGuild(), "music.now.link"), playingTrack.getInfo().uri, false);
        embed.setImage(playingTrack.getInfo().artworkUrl);

        event.getHook().editOriginalEmbeds(embed.build()).queue();
    }

    private String formatTime(long timeInMillis) {
        long hours = timeInMillis / 3600000;
        long minutes = (timeInMillis % 3600000) / 60000;
        long seconds = (timeInMillis % 60000) / 1000;

        if (hours > 0) {
            return String.format("%d:%02d:%02d", hours, minutes, seconds);
        } else {
            return String.format("%d:%02d", minutes, seconds);
        }
    }
}
