package com.fadcam.ui.faditor.tools.sound;

import com.fadcam.ui.faditor.model.AudioParams;
import com.fadcam.ui.faditor.model.SoundClock;
import com.fadcam.ui.faditor.model.Timeline;

import java.lang.reflect.Proxy;
import java.util.ArrayList;

/** The clock the Effects tab sets a sound's keys on, with the playhead somewhere in the film. */
public final class KeyClockDoor {
    private KeyClockDoor() { }

    /** {what a key set now would say, where "go to that key" takes the playhead}. */
    public static long[] at(Timeline tl, AudioParams clip, long playhead) {
        long[] went = {-1};
        SoundEffectsTab.Host host = (SoundEffectsTab.Host) Proxy.newProxyInstance(KeyClockDoor.class.getClassLoader(), new Class<?>[]{SoundEffectsTab.Host.class}, (p, m, a) -> {
            switch (m.getName()) {
                case "playheadMs": return playhead;
                case "soundFromMs": return SoundClock.startOf(tl, (AudioParams) a[0]);
                case "seekTo": went[0] = (Long) a[0]; return null;
                default: throw new IllegalStateException(m.getName());
            }
        });
        CardKeys.Time t = SoundEffectsTab.clock(clip, host, new ArrayList<>());
        long now = t.now();
        t.go(now);
        return new long[]{now, went[0]};
    }
}
