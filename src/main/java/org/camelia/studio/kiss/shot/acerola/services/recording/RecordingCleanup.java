package org.camelia.studio.kiss.shot.acerola.services.recording;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Efface les fichiers d'enregistrement restés sur le disque (envoi échoué, arrêt du bot) une fois le délai passé.
 * L'arborescence est {@code <temporaire>/<serveur>/<session>}.
 */
final class RecordingCleanup {
    private static final Logger logger = LoggerFactory.getLogger(RecordingCleanup.class);

    private RecordingCleanup() {
    }

    static void sweep(Path root, Duration retention, Set<Path> active, Instant now) {
        Instant limit = now.minus(retention);
        for (Path guild : children(root)) {
            for (Path session : children(guild)) {
                if (!active.contains(session) && olderThan(session, limit)) {
                    delete(session);
                }
            }
            // Un dossier de serveur récent peut être en train de recevoir une session.
            if (children(guild).isEmpty() && olderThan(guild, limit)) {
                delete(guild);
            }
        }
    }

    private static List<Path> children(Path directory) {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        // Le bot ne supprime que ses propres dossiers, nommés par des nombres.
        try (Stream<Path> paths = Files.list(directory)) {
            return paths.filter(path -> Files.isDirectory(path) && path.getFileName().toString().matches("\\d+"))
                    .toList();
        } catch (IOException exception) {
            logger.warn("Impossible de parcourir les enregistrements temporaires", exception);
            return List.of();
        }
    }

    private static boolean olderThan(Path path, Instant limit) {
        try (Stream<Path> paths = Files.walk(path)) {
            for (Path current : paths.toList()) {
                if (Files.getLastModifiedTime(current).toInstant().isAfter(limit)) {
                    return false;
                }
            }
            return true;
        } catch (IOException exception) {
            logger.warn("Impossible de dater un enregistrement temporaire", exception);
            return false;
        }
    }

    private static void delete(Path directory) {
        try (Stream<Path> paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException exception) {
            logger.warn("Impossible de supprimer un enregistrement temporaire", exception);
        }
    }
}
