package net.homer.ninjatools;

public final class EffectTimeTest {
    public static void main(String[] args) {
        for (long start : new long[] {0L, 222786594L, 1L << 54}) {
            for (int elapsed = -4; elapsed < 50; elapsed++) {
                for (float partial : new float[] {0F, .125F, .5F, .875F}) {
                    float actual = EffectTime.age(start, start + elapsed, partial);
                    float expected = elapsed + partial;
                    if (actual != expected) throw new AssertionError(actual + " != " + expected);
                }
            }
        }
        for (double start : new double[] {0D, 222786594D, (double) (1L << 40)}) {
            for (int elapsed = -4; elapsed < 50; elapsed++) {
                for (double partial : new double[] {0D, .125D, .5D, .875D}) {
                    float actual = EffectTime.age(start, start + elapsed + partial);
                    if (actual != (float) (elapsed + partial)) throw new AssertionError("Double clock lost interpolation");
                }
            }
        }
        for (double tick : new double[] {0D, 222786594D, 222786594.125D}) {
            double radians = tick * .9D;
            if (Math.abs(Math.sin(EffectTime.angle(radians)) - Math.sin(radians)) > 1E-6D)
                throw new AssertionError("Bounded animation angle changed direction");
        }
        float oldClock = (float) 222786594L + .5F - (float) 222786594L;
        if (oldClock == .5F) throw new AssertionError("Regression setup no longer reproduces");
        System.out.println("PASS: fractional ages, delayed starts, expiration ages, old-world and >2^53 timestamps");
    }
}
