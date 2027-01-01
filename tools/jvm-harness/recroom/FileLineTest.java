import com.fadcam.media.FileLine;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

/** The line a take's files are written on: in order, not on the thread that films, and never more waiting than it may hold. */
public final class FileLineTest {
    static int failed;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "ok    " : "FAIL  ") + what);
        if (!ok) failed++;
    }

    public static void main(String[] a) throws Exception {
        FileLine line = new FileLine();
        List<Integer> seen = new ArrayList<>();
        CountDownLatch open = new CountDownLatch(1);
        long t = System.nanoTime();
        line.then(() -> { try { open.await(); } catch (InterruptedException e) { seen.add(-1); } });
        for (int i = 0; i < 50; i++) { int n = i; line.bytes(1 << 20, () -> seen.add(n)); }
        check((System.nanoTime() - t) / 1_000_000 < 1000 && seen.isEmpty(), "filming goes on while the next file does not open");
        check(!FileLine.allWritten(), "and it is known that a file is not written yet");
        check(!line.settle(200), "a storage that does not answer is not waited for for ever");

        Thread films = new Thread(() -> { for (int i = 50; i < 80; i++) { int n = i; line.bytes(1 << 20, () -> seen.add(n)); } });
        films.start();
        films.join(500);
        check(films.isAlive(), "it holds no more than it may");
        open.countDown();
        films.join(5000);
        check(!films.isAlive() && line.settle(5000), "and goes on when the file is open");
        boolean order = seen.size() == 80;
        for (int i = 0; order && i < 80; i++) order = seen.get(i) == i;
        check(order, "every piece is written, in order");

        line.bytes((int) FileLine.MOST_WAITING + 1, () -> seen.add(99));
        check(line.settle(5000) && seen.get(80) == 99, "one piece bigger than it may hold is written all the same");
        boolean[] self = {true};
        line.then(() -> self[0] = line.settle(5000));
        check(line.settle(5000) && !self[0], "its own thread does not wait for itself");
        line.bytes(10, () -> { throw new IllegalStateException("a step that fails, on purpose"); });
        line.bytes(10, () -> seen.add(100));
        check(line.settle(5000) && seen.get(81) == 100, "a step that fails does not stop the rest");
        check(FileLine.allWritten(), "nor does it leave a file unwritten for ever");
        line.then(() -> { throw new StackOverflowError("one that fails badly, on purpose"); });
        check(line.settle(5000) && FileLine.allWritten(), "nor does one that fails badly");
        CountDownLatch first = new CountDownLatch(1), second = new CountDownLatch(1);
        line.then(() -> { try { first.await(); } catch (InterruptedException e) { } });
        long upTo = FileLine.asked();
        FileLine next = new FileLine();
        next.then(() -> { try { second.await(); } catch (InterruptedException e) { } });
        check(!FileLine.written(upTo), "a film that is not written yet is known as such");
        first.countDown();
        check(line.settle(5000) && FileLine.written(upTo) && !FileLine.allWritten(), "and as written when it is, though the next take still writes");
        second.countDown();
        check(next.settle(5000) && FileLine.allWritten(), "then that one is written too");
        Thread.currentThread().interrupt();
        line.then(() -> { try { Thread.sleep(200); } catch (InterruptedException e) { } seen.add(101); });
        check(line.settle(5000) && Thread.interrupted() && seen.get(82) == 101, "a stop that interrupts still waits for the file");
        System.out.println(failed == 0 ? "FileLine: all passed" : "FileLine: " + failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
