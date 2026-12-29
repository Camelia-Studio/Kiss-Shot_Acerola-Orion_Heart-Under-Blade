package org.camelia.studio.kiss.shot.acerola.utils;

/**
 * Plafonds de ressources du bot, réglables dans {@code .env} : il est partagé entre plusieurs serveurs.
 */
public final class Limits {
    private Limits() {
    }

    public static int musicQueueSize() {
        return positive("MUSIC_MAX_QUEUE_SIZE", 100);
    }

    public static int musicPlayers() {
        return positive("MUSIC_MAX_PLAYERS", 10);
    }

    public static int mediaTasks() {
        return positive("MEDIA_MAX_CONCURRENT", 4);
    }

    public static int mediaTasksPerServer() {
        return positive("MEDIA_MAX_CONCURRENT_PER_SERVER", 2);
    }

    /** Variable absente, illisible ou non positive : la valeur par défaut. */
    private static int positive(String key, int defaultValue) {
        String raw = Configuration.getInstance().getDotenv().get(key);
        if (raw == null) {
            return defaultValue;
        }
        try {
            int value = Integer.parseInt(raw.strip());
            return value > 0 ? value : defaultValue;
        } catch (NumberFormatException exception) {
            return defaultValue;
        }
    }
}
