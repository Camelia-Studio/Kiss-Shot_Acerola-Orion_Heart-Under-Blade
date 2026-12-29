package org.camelia.studio.kiss.shot.acerola.commands.audio;

import java.util.List;
import java.util.Optional;

import org.camelia.studio.kiss.shot.acerola.audio.GuildMusicManager;
import org.camelia.studio.kiss.shot.acerola.audio.PlayerManager;
import org.camelia.studio.kiss.shot.acerola.interfaces.ISlashCommand;
import org.camelia.studio.kiss.shot.acerola.models.ModuleType;
import org.camelia.studio.kiss.shot.acerola.services.ServerLocales;

import net.dv8tion.jda.api.entities.GuildVoiceState;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.managers.AudioManager;

public class RepeatCommand implements ISlashCommand {

    @Override
    public String getName() {
        return "repeat";
    }

    @Override
    public String getDescription() {
        return "Permet de répéter la musique en cours";
    }

    @Override
    public List<OptionData> getOptions() {
        return List.of(
                new OptionData(OptionType.STRING, "mode", "Le mode de répétition").addChoice("Toute la queue", "all")
                        .addChoice("La musique actuelle", "one").addChoice("Désactiver la répétition", "off")
                        .setRequired(true));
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
            event.getHook()
                    .editOriginal(ServerLocales.text(event.getGuild(), "music.not-same-channel"))
                    .queue();
            return;
        }

        String mode = event.getOption("mode").getAsString();
        GuildMusicManager musicManager = PlayerManager.getInstance().getMusicManager(event.getGuild());

        switch (mode) {
            case "all":
                musicManager.scheduler.setLoop(true);
                musicManager.scheduler.setRepeat(false);

                event.getHook().editOriginal(ServerLocales.text(event.getGuild(), "music.repeat.all")).queue();
                break;
            case "one":
                musicManager.scheduler.setLoop(false);
                musicManager.scheduler.setRepeat(true);

                event.getHook().editOriginal(ServerLocales.text(event.getGuild(), "music.repeat.one")).queue();
                break;
            case "off":
                musicManager.scheduler.setLoop(false);
                musicManager.scheduler.setRepeat(false);

                event.getHook().editOriginal(ServerLocales.text(event.getGuild(), "music.repeat.off")).queue();
                break;
        }
    }

}
