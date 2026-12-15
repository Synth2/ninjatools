package net.homer.ninjatools;
public final class LeafKickContactTest {
    public static void main(String[] args) {
        for (long age = -1; age <= 13; age++) {
            int expected = age >= 3 && age <= 5 ? 0 : age >= 7 && age <= 9 ? 1 : -1;
            if (LeafKickContact.hurricaneBeat(age) != expected) throw new AssertionError("Active window: " + age);
        }
        // A double-jumping attacker can strike the opponent's body below them.
        check(true, 3.0, 0, 2.5, 4.3, 0, 1.8);
        check(true, 0, 3.5, 0, 1.8, 0, 1.8);
        check(false, 3.7, 0, 0, 1.8, 0, 1.8);
        check(false, 3, 3, 0, 1.8, 0, 1.8);
        check(false, 0, 0, 3.0, 4.8, 0, 1.8);
        check(false, 0, 0, 0, 1.8, 3.0, 4.8);
        System.out.println("PASS: both active windows, recovery gaps, airborne body overlap, range and vertical exclusions");
    }
    static void check(boolean expected, double dx, double dz, double a, double b, double c, double d) {
        if (LeafKickContact.hurricaneRange(dx,dz,a,b,c,d,3.6) != expected) throw new AssertionError("Hit geometry");
    }
}
