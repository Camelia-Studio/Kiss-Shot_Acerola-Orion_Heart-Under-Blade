package org.camelia.studio.kiss.shot.acerola.audio;

import com.sedmelluq.discord.lavaplayer.player.AudioPlayer;
import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrackSchedulerTest {
    /** Un lecteur déjà occupé : tout part dans la file. */
    private final AudioPlayer player = (AudioPlayer) Proxy.newProxyInstance(
            AudioPlayer.class.getClassLoader(),
            new Class<?>[]{AudioPlayer.class},
            (proxy, method, arguments) -> method.getReturnType() == boolean.class ? false : null);

    @Test
    void aFullQueueRefusesNewTracks() {
        TrackScheduler scheduler = new TrackScheduler(player, 2);

        assertTrue(scheduler.queue(track()));
        assertTrue(scheduler.queue(track()));
        assertFalse(scheduler.queue(track()));
        assertEquals(2, scheduler.getQueue().size());
    }

    @Test
    void repeatingAnEmptyQueueDoesNotFail() {
        TrackScheduler scheduler = new TrackScheduler(player, 2);
        scheduler.setRepeat(true);

        assertDoesNotThrow(() -> scheduler.nextTrack());
    }

    private static AudioTrack track() {
        return (AudioTrack) Proxy.newProxyInstance(
                AudioTrack.class.getClassLoader(),
                new Class<?>[]{AudioTrack.class},
                (proxy, method, arguments) -> null);
    }
}
