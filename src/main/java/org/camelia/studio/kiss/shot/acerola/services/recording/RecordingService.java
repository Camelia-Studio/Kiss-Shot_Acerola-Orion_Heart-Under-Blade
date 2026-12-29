package org.camelia.studio.kiss.shot.acerola.services.recording;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.audio.hooks.ConnectionListener;
import net.dv8tion.jda.api.audio.hooks.ConnectionStatus;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.GuildVoiceState;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.concrete.StageChannel;
import net.dv8tion.jda.api.entities.channel.middleman.AudioChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import net.dv8tion.jda.api.managers.AudioManager;
import org.camelia.studio.kiss.shot.acerola.audio.PlayerManager;
import org.camelia.studio.kiss.shot.acerola.services.ServerLocales;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;

public class RecordingService {
    private static volatile RecordingService INSTANCE;
    private static final Logger logger = LoggerFactory.getLogger(RecordingService.class);

    private final RecordingConfig config;
    private final AudioTranscoder transcoder;
    private final Map<Long, ActiveRecording> recordings = new ConcurrentHashMap<>();
    private final Map<Long, ScheduledFuture<?>> emptyStopTasks = new ConcurrentHashMap<>();
    private final Map<Long, ScheduledFuture<?>> maxDurationTasks = new ConcurrentHashMap<>();
    // Deux fils : la conversion d'un enregistrement ne doit pas retarder l'arrêt d'un autre.
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "recording-empty-channel-watchdog");
        thread.setDaemon(true);
        return thread;
    });

    private RecordingService(RecordingConfig config, AudioTranscoder transcoder) {
        this.config = config;
        this.transcoder = transcoder;
        scheduler.scheduleWithFixedDelay(this::sweepTemporaryFiles, 0, 5, TimeUnit.MINUTES);
    }

    public static RecordingService getInstance() {
        RecordingService instance = INSTANCE;
        if (instance == null) {
            synchronized (RecordingService.class) {
                instance = INSTANCE;
                if (instance == null) {
                    RecordingConfig config = RecordingConfig.fromEnv();
                    instance = new RecordingService(config, new FfmpegAudioTranscoder(config.ffmpegCommand()));
                    INSTANCE = instance;
                }
            }
        }
        return instance;
    }

    public static boolean hasActiveRecordingIfInitialized(long guildId) {
        return INSTANCE != null && INSTANCE.hasActiveRecording(guildId);
    }

    public static void cleanupGuildIfInitialized(Guild guild) {
        if (INSTANCE != null) {
            INSTANCE.cleanupGuild(guild);
        }
    }

    public synchronized void startRecording(
            Guild guild,
            AudioChannel channel,
            GuildMessageChannel outputChannel,
            Member startedBy,
            RecordingMode mode) throws IOException {
        long guildId = guild.getIdLong();
        if (recordings.containsKey(guildId)) {
            throw new RecordingStateException("record.already-running");
        }
        if (recordings.size() >= config.maxConcurrent()) {
            throw new RecordingStateException("record.too-many");
        }

        AudioManager audioManager = guild.getAudioManager();
        if (audioManager.isConnected() && audioManager.getConnectedChannel().getIdLong() != channel.getIdLong()) {
            throw new RecordingStateException("record.other-channel");
        }

        VoiceRecordingSession session = new VoiceRecordingSession(
                guild.getId(),
                channel.getName(),
                mode,
                sessionDirectory(guildId),
                Instant.now(),
                config.mp3BitrateKbps());
        ActiveRecording activeRecording = new ActiveRecording(
                session,
                channel.getIdLong(),
                channel.getName(),
                outputChannel,
                startedBy.getIdLong());

        recordings.put(guildId, activeRecording);
        maxDurationTasks.put(guildId, scheduler.schedule(
                () -> stopAfterMaxDuration(guild, activeRecording),
                config.maxDuration().toSeconds(),
                TimeUnit.SECONDS));
        audioManager.setSelfDeafened(false);
        audioManager.setReceivingHandler(new VoiceRecordingReceiveHandler(session, guild.getSelfMember().getId()));

        if (!audioManager.isConnected()) {
            audioManager.openAudioConnection(channel);
        }

        requestToSpeakOnStage(channel, audioManager);
        refreshEmptyChannelTimeout(guild);
    }

    public synchronized RecordingStopOutcome stopRecording(Guild guild, Member requester) throws IOException {
        ActiveRecording activeRecording = recordings.get(guild.getIdLong());
        if (activeRecording == null) {
            throw new RecordingStateException("record.none-on-server");
        }
        if (!canStop(activeRecording, requester)) {
            throw new RecordingStateException("record.cannot-stop");
        }

        RecordingStopResult result = stopRecordingInternal(guild);
        return new RecordingStopOutcome(result, activeRecording.outputChannel());
    }

    private boolean canStop(ActiveRecording activeRecording, Member requester) {
        if (requester == null) {
            return false;
        }
        if (requester.getIdLong() == activeRecording.startedById()) {
            return true;
        }
        if (requester.hasPermission(Permission.ADMINISTRATOR)) {
            return true;
        }

        GuildVoiceState voiceState = requester.getVoiceState();
        return voiceState != null
                && voiceState.inAudioChannel()
                && voiceState.getChannel().getIdLong() == activeRecording.channelId();
    }

    private synchronized RecordingStopResult stopRecordingInternal(Guild guild) throws IOException {
        long guildId = guild.getIdLong();
        ActiveRecording activeRecording = recordings.remove(guildId);
        if (activeRecording == null) {
            throw new RecordingStateException("record.none-on-server");
        }

        cancelEmptyChannelTimeout(guildId);
        cancelMaxDuration(guildId);
        AudioManager audioManager = guild.getAudioManager();
        audioManager.setReceivingHandler(null);

        RecordingStopResult result = activeRecording.session().stop(transcoder);
        if (!PlayerManager.isMusicPlayingIfInitialized(guild)) {
            audioManager.closeAudioConnection();
        }

        return result;
    }

    public synchronized void cleanupGuild(Guild guild) {
        long guildId = guild.getIdLong();
        ActiveRecording activeRecording = recordings.remove(guildId);
        cancelEmptyChannelTimeout(guildId);
        cancelMaxDuration(guildId);

        AudioManager audioManager = guild.getAudioManager();
        audioManager.setReceivingHandler(null);
        audioManager.setConnectionListener(null);

        if (activeRecording != null) {
            try {
                activeRecording.session().discard();
            } catch (IOException exception) {
                logger.error("Impossible de supprimer l'enregistrement temporaire du serveur {}", guildId, exception);
            }
        }

        if (!PlayerManager.isMusicPlayingIfInitialized(guild)) {
            audioManager.closeAudioConnection();
        }
    }

    public Optional<RecordingStatus> getStatus(long guildId) {
        ActiveRecording activeRecording = recordings.get(guildId);
        if (activeRecording == null) {
            return Optional.empty();
        }

        VoiceRecordingSession session = activeRecording.session();
        return Optional.of(new RecordingStatus(
                activeRecording.channelName(),
                session.mode(),
                session.startedAt(),
                Duration.between(session.startedAt(), Instant.now()),
                session.openFileCount()));
    }

    public boolean hasActiveRecording(long guildId) {
        return recordings.containsKey(guildId);
    }

    public boolean isRecordingChannel(long guildId, long channelId) {
        ActiveRecording activeRecording = recordings.get(guildId);
        return activeRecording != null && activeRecording.channelId() == channelId;
    }

    public void recordBotAudio(long guildId, byte[] pcm) {
        ActiveRecording activeRecording = recordings.get(guildId);
        if (activeRecording == null) {
            return;
        }

        try {
            activeRecording.session().recordBotAudio(pcm);
        } catch (IOException e) {
            logger.error("Impossible d'écrire la piste musique du bot", e);
        }
    }

    public void refreshEmptyChannelTimeout(Guild guild) {
        long guildId = guild.getIdLong();
        ActiveRecording activeRecording = recordings.get(guildId);
        if (activeRecording == null) {
            cancelEmptyChannelTimeout(guildId);
            return;
        }

        AudioManager audioManager = guild.getAudioManager();
        if (!audioManager.isConnected() || audioManager.getConnectedChannel() == null) {
            return;
        }

        long realMembersCount = audioManager.getConnectedChannel().getMembers().stream()
                .filter(member -> !member.getUser().isBot())
                .count();

        if (realMembersCount > 0) {
            cancelEmptyChannelTimeout(guildId);
            return;
        }

        emptyStopTasks.computeIfAbsent(guildId, ignored -> scheduler.schedule(
                () -> stopAfterEmptyTimeout(guild),
                config.emptyChannelTimeout().toSeconds(),
                TimeUnit.SECONDS));
    }

    private void stopAfterEmptyTimeout(Guild guild) {
        long guildId = guild.getIdLong();
        ActiveRecording activeRecording = recordings.get(guildId);
        if (activeRecording == null) {
            return;
        }

        AudioManager audioManager = guild.getAudioManager();
        if (audioManager.isConnected() && audioManager.getConnectedChannel() != null) {
            long realMembersCount = audioManager.getConnectedChannel().getMembers().stream()
                    .filter(member -> !member.getUser().isBot())
                    .count();
            if (realMembersCount > 0) {
                cancelEmptyChannelTimeout(guildId);
                return;
            }
        }

        stopAndUpload(guild, activeRecording, result -> ServerLocales.text(guild, "record.empty-timeout",
                config.emptyChannelTimeout().toSeconds(), formatDuration(result.duration())));
    }

    private void stopAfterMaxDuration(Guild guild, ActiveRecording expected) {
        stopAndUpload(guild, expected, result -> ServerLocales.text(guild, "record.max-duration",
                config.maxDuration().toMinutes(), formatDuration(result.duration())));
    }

    /** Arrêt décidé par le bot ; sans effet si l'enregistrement attendu est déjà terminé. */
    private void stopAndUpload(
            Guild guild,
            ActiveRecording expected,
            Function<RecordingStopResult, String> message) {
        try {
            RecordingStopResult result;
            synchronized (this) {
                if (recordings.get(guild.getIdLong()) != expected) {
                    return;
                }
                result = stopRecordingInternal(guild);
            }
            RecordingDiscordUploader.upload(expected.outputChannel(), result, message.apply(result), failure ->
                    expected.outputChannel()
                            .sendMessage(ServerLocales.text(guild, "record.send-failed",
                                    failure.getMessage(), config.failedRetention().toHours()))
                            .queue());
        } catch (Exception e) {
            logger.error("Impossible d'arrêter automatiquement l'enregistrement du serveur {}", guild.getId(), e);
        }
    }

    public Duration maxDuration() {
        return config.maxDuration();
    }

    public Duration failedRetention() {
        return config.failedRetention();
    }

    private void sweepTemporaryFiles() {
        try {
            Set<Path> active = recordings.values().stream()
                    .map(recording -> recording.session().directory())
                    .collect(Collectors.toSet());
            RecordingCleanup.sweep(config.tempDirectory(), config.failedRetention(), active, Instant.now());
        } catch (RuntimeException exception) {
            logger.warn("Nettoyage des enregistrements temporaires impossible", exception);
        }
    }

    private void cancelMaxDuration(long guildId) {
        ScheduledFuture<?> task = maxDurationTasks.remove(guildId);
        if (task != null) {
            task.cancel(false);
        }
    }

    private void cancelEmptyChannelTimeout(long guildId) {
        ScheduledFuture<?> task = emptyStopTasks.remove(guildId);
        if (task != null) {
            task.cancel(false);
        }
    }

    private Path sessionDirectory(long guildId) {
        return config.tempDirectory().resolve(String.valueOf(guildId)).resolve(String.valueOf(System.currentTimeMillis()));
    }

    private void requestToSpeakOnStage(AudioChannel channel, AudioManager audioManager) {
        audioManager.setConnectionListener(new ConnectionListener() {
            @Override
            public void onStatusChange(ConnectionStatus status) {
                if (status != ConnectionStatus.CONNECTED) {
                    return;
                }
                if (channel.getType() == ChannelType.STAGE && channel instanceof StageChannel stageChannel) {
                    stageChannel.requestToSpeak().queue(
                            ignored -> audioManager.setConnectionListener(null),
                            error -> audioManager.setConnectionListener(null));
                } else {
                    audioManager.setConnectionListener(null);
                }
            }
        });
    }

    public static String formatDuration(Duration duration) {
        long seconds = duration.toSeconds();
        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;
        long remainingSeconds = seconds % 60;
        if (hours > 0) {
            return "%dh %02dm %02ds".formatted(hours, minutes, remainingSeconds);
        }
        return "%dm %02ds".formatted(minutes, remainingSeconds);
    }

    private record ActiveRecording(
            VoiceRecordingSession session,
            long channelId,
            String channelName,
            GuildMessageChannel outputChannel,
            long startedById) {
    }

    public static class RecordingStateException extends RuntimeException {
        public RecordingStateException(String message) {
            super(message);
        }
    }
}
