package org.camelia.studio.kiss.shot.acerola.services.recording;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecordingCleanupTest {
    private static final Instant NOW = Instant.parse("2026-12-29T12:00:00Z");

    @TempDir
    Path root;

    @Test
    void onlyExpiredSessionsOfTheBotAreDeleted() throws IOException {
        Path expired = file("111/1", Duration.ofHours(25));
        Path recent = file("111/2", Duration.ofHours(2));
        Path active = file("222/3", Duration.ofHours(25));
        Path foreign = file("other/4", Duration.ofHours(25));
        Path alone = file("333/5", Duration.ofHours(25));
        age(root.resolve("333"), Duration.ofHours(25));

        RecordingCleanup.sweep(root, Duration.ofHours(24), Set.of(active.getParent()), NOW);

        assertFalse(Files.exists(expired.getParent()));
        assertTrue(Files.exists(recent));
        assertTrue(Files.exists(active));
        assertTrue(Files.exists(foreign));
        assertFalse(Files.exists(alone.getParent()));
    }

    private Path file(String session, Duration age) throws IOException {
        Path directory = Files.createDirectories(root.resolve(session));
        Path file = Files.writeString(directory.resolve("recording.mp3"), "audio");
        age(file, age);
        age(directory, age);
        return file;
    }

    private static void age(Path path, Duration age) throws IOException {
        Files.setLastModifiedTime(path, FileTime.from(NOW.minus(age)));
    }
}
