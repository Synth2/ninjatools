package net.homer.ninjatools;

/** Keep world timestamps as longs; convert only their small difference for rendering. */
final class EffectTime {
    private EffectTime() {}

    static float age(long start, long now, float partialTick) {
        return (float) (now - start) + partialTick;
    }
    static float age(double start, double now) {
        return (float) (now - start);
    }

    /** Bound radians in double precision before handing them to float render APIs. */
    static float angle(double radians) {
        return (float) (radians % (Math.PI * 2.0D));
    }
}

