package org.camelia.studio.kiss.shot.acerola.services.recording;

import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import net.dv8tion.jda.api.utils.FileUpload;
import org.camelia.studio.kiss.shot.acerola.services.ServerLocales;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

public final class RecordingDiscordUploader {
    private static final Logger logger = LoggerFactory.getLogger(RecordingDiscordUploader.class);
    private static final int MAX_FILES_PER_MESSAGE = 10;

    private RecordingDiscordUploader() {
    }

    public static void upload(
            GuildMessageChannel channel,
            RecordingStopResult result,
            String message,
            Consumer<Throwable> failureHandler) {
        List<RecordingArtifact> uploadableFiles = result.files()
                .stream()
                .filter(file -> isUploadable(channel, file))
                .toList();

        // Un fichier qui n'a pas pu partir reste sur le disque jusqu'au nettoyage.
        boolean complete = uploadableFiles.size() == result.files().size();

        if (uploadableFiles.isEmpty()) {
            String emptyMessage = ServerLocales.text(channel.getGuild(),
                    result.files().isEmpty() ? "record.no-file" : "record.all-too-large");
            channel.sendMessage(message + "\n" + emptyMessage).queue(null, failureHandler);
            return;
        }

        List<List<RecordingArtifact>> batches = batches(uploadableFiles);
        AtomicInteger remaining = new AtomicInteger(batches.size());
        AtomicBoolean failed = new AtomicBoolean(!complete);

        for (int i = 0; i < batches.size(); i++) {
            List<FileUpload> uploads = batches.get(i)
                    .stream()
                    .map(file -> FileUpload.fromData(file.path(), file.fileName()))
                    .toList();
            String content = i == 0 ? message : ServerLocales.text(channel.getGuild(), "record.continued");

            channel.sendFiles(uploads).addContent(content).queue(
                    success -> closeUploads(uploads, result, remaining, failed),
                    failure -> {
                        failed.set(true);
                        closeUploads(uploads, result, remaining, failed);
                        failureHandler.accept(failure);
                    });
        }
    }

    private static boolean isUploadable(GuildMessageChannel channel, RecordingArtifact file) {
        try {
            long maxFileSize = channel.getGuild().getMaxFileSize();
            long size = Files.size(file.path());
            if (size <= maxFileSize) {
                return true;
            }
            channel.sendMessage(
                    ServerLocales.text(channel.getGuild(), "record.file-too-large",
                            file.fileName(), maxFileSize / 1024 / 1024))
                    .queue();
            return false;
        } catch (IOException e) {
            logger.warn("Impossible de vérifier la taille d'un enregistrement ({})", e.getClass().getSimpleName());
            return true;
        }
    }

    private static List<List<RecordingArtifact>> batches(List<RecordingArtifact> files) {
        List<List<RecordingArtifact>> batches = new ArrayList<>();
        for (int i = 0; i < files.size(); i += MAX_FILES_PER_MESSAGE) {
            batches.add(files.subList(i, Math.min(i + MAX_FILES_PER_MESSAGE, files.size())));
        }
        return batches;
    }

    private static void closeUploads(
            List<FileUpload> uploads,
            RecordingStopResult result,
            AtomicInteger remaining,
            AtomicBoolean failed) {
        for (FileUpload upload : uploads) {
            try {
                upload.close();
            } catch (IOException e) {
                logger.warn("Impossible de fermer un upload Discord", e);
            }
        }
        if (remaining.decrementAndGet() == 0 && !failed.get()) {
            result.deleteFilesQuietly();
        }
    }
}
