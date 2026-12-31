package tv.orson;

public final class BufferTest {
    static final int MB = 1 << 20;
    public static void main(String[] args) {
        int maxBytes = 138 * MB;
        int cap = AdaptiveLoadControl.budget(maxBytes, 256L * MB, 55L * MB);
        assert cap <= 103 * MB && cap > 102 * MB;
        assert cap % 65536 == 0;
        assert AdaptiveLoadControl.budget(maxBytes, 512L * MB, 30L * MB) == 112 * MB;
        assert AdaptiveLoadControl.budget(maxBytes, 128L * MB, 100L * MB) < 17 * MB;
        assert AdaptiveLoadControl.budget(12 * MB, 512L * MB, 0) == 12 * MB;
        assert AdaptiveLoadControl.budget(maxBytes, 96L * MB, 96L * MB) == 8 * MB;
        BufferWindow w = new BufferWindow();
        // Stable fetch. Stop at 34 s, then wait until <18 s to refill.
        assert w.shouldFill(true, 0, 0, 0, 1, false);
        assert w.shouldFill(true, 1300, 0, 33000000, 1, false);
        assert !w.shouldFill(true, 1450, 0, 34000000, 1, false);
        assert !w.shouldFill(true, 4000, 2400000, 31600000, 1, false);
        assert w.shouldFill(true, 18500, 17000000, 17000000, 1, false);
        // Media advances by just 1.5 s over 2 real seconds: increase cover to 48 s.
        assert w.shouldFill(true, 20500, 19000000, 16500000, 1, false);
        assert w.shouldFill(true, 21200, 19700000, 35000000, 1, false);
        assert !w.shouldFill(true, 21900, 20400000, 48000000, 1, false);
        assert w.shouldFill(true, 42200, 40700000, 27000000, 1, false);
        // Rebuffer increases cover to 60 s. The byte ceiling always wins.
        assert w.shouldFill(true, 45500, 44000000, 0, 1, true);
        assert w.shouldFill(true, 47000, 44000000, 55000000, 1, false);
        assert !w.shouldFill(false, 47200, 44000000, 55000000, 1, false);
        assert w.shouldFill(true, 65000, 62000000, 37000000, 1, false);
        assert !w.shouldFill(true, 66600, 63600000, 60000000, 1, false);
        assert !w.shouldFill(true, 146000, 100000000, 20000000, 1, false);
        // A seek must not trigger the slow-path estimator.
        assert w.shouldFill(true, 146010, 100010000, 0, 1, false);
        assert w.shouldFill(true, 148100, 10000000, 0, 1, false);
        assert !w.shouldFill(true, 149000, 10000000, 35000000, 1, false);
        // Faster playback automatically compensates, still capped at 60s.
        assert w.shouldFill(true, 157000, 18000000, 27000000, 2, false);
        assert w.shouldFill(true, 158000, 20000000, 59000000, 2, false);
        assert !w.shouldFill(true, 159000, 22000000, 60000000, 2, false);
        w.shouldFill(true, 160000, 23000000, 0, 2, true);
        w.reset();
        assert !w.shouldFill(true, 161000, 0, 19000000, 1, false);
        assert !w.shouldFill(false, 161001, 1, 1, 1, true);
        for (int i=0;i<500000;i++) {
            assert !w.shouldFill(false, 162000+i, i*1000L, i*100L, 1, false);
            assert w.shouldFill(true, 162000+i, i*1000L, i, 1, false);
        }
        System.out.println("Buffer tests passed: budget, rates, rebuffer, seek, cap, reset, 1M decisions.");
    }
}
