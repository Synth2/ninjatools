package net.homer.ninjatools;

/** Geometry and short active windows for the airborne Hurricane kick. */
final class LeafKickContact {
    private LeafKickContact() {}

    static int hurricaneBeat(long age) {
        return age >= 3 && age <= 5 ? 0 : age >= 7 && age <= 9 ? 1 : -1;
    }

    static boolean hurricaneRange(double dx, double dz, double playerMinY, double playerMaxY,
                                  double targetMinY, double targetMaxY, double reach) {
        return dx * dx + dz * dz <= reach * reach
                && targetMaxY >= playerMinY - 1.0D
                && targetMinY <= playerMaxY + 1.0D;
    }
}
