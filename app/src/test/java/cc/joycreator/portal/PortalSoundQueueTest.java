package cc.joycreator.portal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import org.junit.Test;

public class PortalSoundQueueTest {

    @Test(timeout = 5000)
    public void tooMuchWaitingDropsTheOldest() throws InterruptedException {
        PortalSoundQueue q = new PortalSoundQueue();
        byte[][] all = new byte[PortalSoundQueue.MOST + 1][4];
        for (byte[] piece : all) q.put(piece);
        assertEquals(PortalSoundQueue.FIRST, q.size());
        assertSame(all[all.length - PortalSoundQueue.FIRST], q.take());
        assertSame(all[all.length - PortalSoundQueue.FIRST + 1], q.take());
    }

    @Test(timeout = 5000)
    public void afterRunningDryItGathersAFewFirst() throws InterruptedException {
        PortalSoundQueue q = new PortalSoundQueue();
        for (int i = 0; i < PortalSoundQueue.FIRST; i++) q.put(new byte[4]);
        for (int i = 0; i < PortalSoundQueue.FIRST; i++) q.take();
        int[] got = {0};
        Thread t = new Thread(() -> {
            try {
                q.take();
                got[0]++;
            } catch (InterruptedException ignored) { }
        });
        t.start();
        while (t.getState() != Thread.State.WAITING) Thread.sleep(5);
        for (int i = 1; i < PortalSoundQueue.FIRST; i++) q.put(new byte[4]);
        Thread.sleep(50);
        assertEquals(0, got[0]);
        q.put(new byte[4]);
        t.join();
        assertEquals(1, got[0]);
    }
}
