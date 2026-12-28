package skylyn.minecraft.core;

import java.util.UUID;

public final class HeatSiteRetrySmoke {
    public static void main(String[] args) {
        var gate = new HeatSiteRetry<String>();
        var a = new HeatSiteRetry.Site<>("furnace-A", UUID.randomUUID());
        var replacement = new HeatSiteRetry.Site<>("furnace-A", UUID.randomUUID());
        var b = new HeatSiteRetry.Site<>("furnace-B", UUID.randomUUID());
        assert gate.mayRetry(a, 0) && !gate.mayRetry(null, 0) && !gate.mayRetry(a, -1);
        assert gate.defer(a, 100) == 300;
        // Sixteen peers share one cooldown, regardless of recipe or actor identity.
        for (int t = 100; t < 300; t++) for (int peer = 0; peer < 16; peer++) {
            assert !gate.mayRetry(a, t);
            assert gate.defer(a, t) == 300;
        }
        assert gate.tracked(a) && gate.mayRetry(a, 300);
        assert gate.defer(a, 300) == 700;
        assert gate.defer(a, 700) == 1500;
        assert gate.defer(a, 1500) == 2700;
        assert gate.defer(a, 2700) == 3900;
        assert gate.mayRetry(replacement, 2701) && gate.mayRetry(b, 2701);
        assert !gate.verifiedAvailable(replacement) && !gate.verifiedAvailable(b);
        assert !gate.mayRetry(a, 2701);
        // A fresh native empty observation resets the episode, not task credit.
        assert gate.verifiedAvailable(a) && !gate.tracked(a) && gate.mayRetry(a, 2701);
        assert gate.defer(a, 2701) == 2901;
        assert gate.defer(replacement, 2702) == 2902;
        assert !gate.verifiedAvailable(a) && !gate.mayRetry(replacement, 2800);
        assert gate.verifiedAvailable(replacement);
        assert gate.defer(b, Long.MAX_VALUE - 10) == Long.MAX_VALUE;
        assert !gate.mayRetry(b, Long.MAX_VALUE - 1) && gate.mayRetry(b, Long.MAX_VALUE);
        // Deterministic scheduler model, a permanently occupied site, 12000 ticks.
        // Only a due probe can return another negative observation; no output or mutation modeled.
        gate = new HeatSiteRetry<>();
        int oldAttempts = 0, newAttempts = 0;
        for (int t = 0; t < 12000; t += 20) for (int peer = 0; peer < 16; peer++) {
            oldAttempts++;
            if (gate.mayRetry(a, t)) { newAttempts++; gate.defer(a, t); }
        }
        assert oldAttempts == 9600 && newAttempts == 12 : newAttempts;
        System.out.println("HeatSiteRetrySmoke OK: synthetic occupied-site checks " + oldAttempts + " -> " + newAttempts);
    }
}
