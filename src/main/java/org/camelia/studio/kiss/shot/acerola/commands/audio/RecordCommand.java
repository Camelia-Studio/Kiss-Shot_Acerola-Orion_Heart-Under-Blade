package org.camelia.studio.kiss.shot.acerola.commands.audio;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.GuildVoiceState;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.middleman.AudioChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.DefaultMemberPermissions;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import org.camelia.studio.kiss.shot.acerola.interfaces.ISlashCommand;
import org.camelia.studio.kiss.shot.acerola.models.ModuleType;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.services.ServerLocales;
import org.camelia.studio.kiss.shot.acerola.services.recording.RecordingDiscordUploader;
import org.camelia.studio.kiss.shot.acerola.services.recording.RecordingMode;
import org.camelia.studio.kiss.shot.acerola.services.recording.RecordingService;
import org.camelia.studio.kiss.shot.acerola.services.recording.RecordingStatus;
import org.camelia.studio.kiss.shot.acerola.services.recording.RecordingStopOutcome;
import org.camelia.studio.kiss.shot.acerola.services.recording.RecordingStopResult;
import org.camelia.studio.kiss.shot.acerola.utils.Messages;

import java.util.List;
import java.util.Optional;

public class RecordCommand implements ISlashCommand {
    private static final String ACTION_START = "start";
    private static final String ACTION_STOP = "stop";
    private static final String ACTION_STATUS = "status";

    private final RecordingService recordingService = RecordingService.getInstance();

    @Override
    public String getName() {
        return "record";
    }

    @Override
    public String getDescription() {
        return "Enregistre un salon vocal et envoie le résultat en MP3";
    }

    @Override
    public DefaultMemberPermissions defaultPermissions() {
        return DefaultMemberPermissions.enabledFor(Permission.MANAGE_CHANNEL);
    }

    @Override
    public List<OptionData> getOptions() {
        return List.of(
                new OptionData(OptionType.STRING, "action", "Action à effectuer", true)
                        .addChoice("Démarrer", ACTION_START)
                        .addChoice("Arrêter", ACTION_STOP)
                        .addChoice("Statut", ACTION_STATUS),
                new OptionData(OptionType.STRING, "mode", "Mode d'enregistrement", false)
                        .addChoice("Mix unique", RecordingMode.MIX.optionValue())
                        .addChoice("Une piste par voix", RecordingMode.TRACKS.optionValue()));
    }

    @Override
    public Optional<ModuleType> requiredModule() {
        return Optional.of(ModuleType.VOICE_RECORDING);
    }

    @Override
    public void execute(SlashCommandInteractionEvent event) {
        Member member = event.getMember();
        if (member == null) {
            event.reply(ServerLocales.text(null, "error.guild-only"))
                    .setEphemeral(true)
                    .queue();
            return;
        }

        ServerLocale locale = ServerLocales.of(event.getGuild());
        String action = event.getOption("action").getAsString();
        switch (action) {
            case ACTION_START -> start(event, member, locale);
            case ACTION_STOP -> stop(event, member, locale);
            case ACTION_STATUS -> status(event, locale);
            default -> event.reply(Messages.get(locale, "record.unknown-action")).setEphemeral(true).queue();
        }
    }

    private void start(SlashCommandInteractionEvent event, Member member, ServerLocale locale) {
        GuildVoiceState voiceState = member.getVoiceState();
        if (voiceState == null || !voiceState.inAudioChannel()) {
            event.reply(Messages.get(locale, "record.not-in-voice"))
                    .setEphemeral(true)
                    .queue();
            return;
        }

        event.deferReply().queue();
        OptionMapping modeOption = event.getOption("mode");
        RecordingMode mode = modeOption == null ? RecordingMode.MIX : RecordingMode.fromOption(modeOption.getAsString());
        AudioChannel channel = voiceState.getChannel();

        try {
            recordingService.startRecording(
                    event.getGuild(),
                    channel,
                    event.getChannel().asGuildMessageChannel(),
                    member,
                    mode);
            event.getHook().editOriginal(Messages.get(
                            locale, "record.started", channel.getName(), member.getAsMention(), label(locale, mode),
                            recordingService.maxDuration().toMinutes()))
                    .queue();
        } catch (Exception e) {
            event.getHook().editOriginal(Messages.get(locale, "record.start-failed", reason(locale, e))).queue();
        }
    }

    private void stop(SlashCommandInteractionEvent event, Member member, ServerLocale locale) {
        event.deferReply().queue();
        try {
            RecordingStopOutcome outcome = recordingService.stopRecording(event.getGuild(), member);
            RecordingStopResult result = outcome.result();
            event.getHook().editOriginal(Messages.get(locale, "record.stopping")).queue();
            String message = Messages.get(locale, "record.finished", result.channelName(),
                    label(locale, result.mode()), RecordingService.formatDuration(result.duration()));
            RecordingDiscordUploader.upload(outcome.outputChannel(), result, message, failure ->
                    event.getHook().editOriginal(Messages.get(locale, "record.upload-failed",
                                    failure.getMessage(), recordingService.failedRetention().toHours()))
                            .queue());
        } catch (Exception e) {
            event.getHook().editOriginal(Messages.get(locale, "record.stop-failed", reason(locale, e))).queue();
        }
    }

    private void status(SlashCommandInteractionEvent event, ServerLocale locale) {
        Optional<RecordingStatus> status = recordingService.getStatus(event.getGuild().getIdLong());
        if (status.isEmpty()) {
            event.reply(Messages.get(locale, "record.none")).setEphemeral(true).queue();
            return;
        }

        RecordingStatus recordingStatus = status.get();
        event.reply(Messages.get(
                        locale,
                        "record.status",
                        recordingStatus.channelName(),
                        label(locale, recordingStatus.mode()),
                        RecordingService.formatDuration(recordingStatus.duration()),
                        recordingStatus.fileCount()))
                .setEphemeral(true)
                .queue();
    }

    /** Les refus du service portent une clé de texte ; les autres erreurs gardent leur message technique. */
    private static String reason(ServerLocale locale, Exception exception) {
        return exception instanceof RecordingService.RecordingStateException
                ? Messages.get(locale, exception.getMessage())
                : exception.getMessage();
    }

    private static String label(ServerLocale locale, RecordingMode mode) {
        return Messages.get(locale, mode == RecordingMode.TRACKS ? "record.mode.tracks" : "record.mode.mix");
    }
}
