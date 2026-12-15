package net.homer.ninjatools;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * The Wood Dragon's one path, shared by the server (WoodDragon: where its mouth is, to carry them) and the client
 * (WoodDragonClient: where to draw it). Plain Vec3 maths only, so a dedicated server never touches client code.
 * The body always slides along this line behind its head, like a snake:
 * ground on your side -> up and over -> behind them -> a loose coil round them -> the neck out, head by theirs (E)
 * -> the BITE (F1: its mouth on them) -> up and back to the APEX (F3) -> a head-first dive (F5: its mouth, with them,
 * hits the ground where they stood) -> straight on down into the ground until it's gone.
 * Timeline: WoodDragon (BURST, RISE, BITE_AT, FLY_AT, APEX_AT, CRUSH_AT, SINK_AT, END).
 */
final class WoodDragonPath {
    final List<Vec3> line = new ArrayList<>();
    double[] cum;
    /** Arc lengths: the head by theirs, the bite, the apex, the impact, the end. */
    double aE;
    double aF1;
    double aF3;
    double aF5;
    double total;
    /** Body length (head to tail tip). */
    double body;
    final double s;
    final double hs;

    private WoodDragonPath(double s) {
        this.s = s;
        this.hs = s * 1.35D;
    }

    /** How hard the coil grips at this age (0 loose .. 0.5), only while it squeezes. */
    static float grip(float age) {
        if (age < WoodDragon.RISE || age >= WoodDragon.BITE_AT) {
            return 0.0F;
        }
        float k = ((age - WoodDragon.RISE) % WoodDragon.SQUEEZE_EVERY) / WoodDragon.SQUEEZE_EVERY;
        return 0.5F * (float) Math.max(0.0D, Math.sin(k * Math.PI));
    }

    /** G = their feet where they stood, H tall, W wide, d (flat, unit) towards the caster. */
    static WoodDragonPath build(Vec3 G, double H, double W, Vec3 d, float grip) {
        double s = WoodDragon.thickness(H);
        WoodDragonPath p = new WoodDragonPath(s);
        double g = WoodDragon.reach(H);
        Vec3 r = new Vec3(-d.f_82481_, 0.0D, d.f_82479_);
        Vec3 up = new Vec3(0, 1, 0);
        double R = (W * 0.5D + s * 0.5D + 0.15D) * (1.0D - 0.15D * grip);
        List<Vec3> c = new ArrayList<>();
        c.add(at(G, d, 13 * g, r, 8 * g, -2 * s));
        c.add(at(G, d, 12 * g, r, 7 * g, -0.3 * s));
        c.add(at(G, d, 10 * g, r, 5.5 * g, H + 2.5 * s));
        c.add(at(G, d, 4 * g, r, 2 * g, H + 3.5 * s));
        c.add(at(G, d, -1.5 * g, r, 0, H + 2.8 * s));
        c.add(at(G, d, -(R + 0.8 * s), r, 0, H * 0.5D + 1.1 * s));
        // The coil: loose round them (like it held Kurama), from above their shoulders down past their feet.
        double a0 = Math.atan2(-d.f_82481_, -d.f_82479_);
        double turns = 1.6D;
        int n = 14;
        double aEnd = a0;
        double top = H * 0.5D + 1.0D * s;
        double bottom = H * 0.5D - 0.7D * s;
        for (int i = 0; i <= n; i++) {
            double k = i / (double) n;
            double a = a0 + k * turns * Math.PI * 2.0D;
            aEnd = a;
            c.add(new Vec3(G.f_82479_ + Math.cos(a) * R, G.f_82480_ + top + (bottom - top) * k, G.f_82481_ + Math.sin(a) * R));
        }
        Vec3 o = new Vec3(Math.cos(aEnd), 0.0D, Math.sin(aEnd));
        c.add(G.m_82549_(o.m_82490_(R + 1.6D * s)).m_82520_(0.0D, H * 0.45D, 0.0D));
        c.add(G.m_82549_(o.m_82490_(R + 2.4D * s)).m_82520_(0.0D, H + 1.6D * s, 0.0D));
        Vec3 E = G.m_82549_(o.m_82490_(R + 1.3D * s)).m_82520_(0.0D, H + 0.9D * s, 0.0D);
        int iE = c.size();
        c.add(E);
        // The bite: the head comes in so its mouth (hs ahead of the head) closes on their middle.
        Vec3 mid = G.m_82520_(0.0D, H * 0.5D, 0.0D);
        Vec3 in = mid.m_82546_(E);
        in = in.m_82556_() < 1.0E-4D ? o.m_82490_(-1.0D) : in.m_82541_();
        int iF1 = c.size();
        c.add(mid.m_82546_(in.m_82490_(p.hs)));
        // Up and back, over the top, and a head-first dive.
        c.add(at(G, d, -3 * g, r, -1 * g, H + 8 * g));
        int iF3 = c.size();
        c.add(at(G, d, -2 * g, r, -0.5 * g, H + 15 * g));
        c.add(at(G, d, 0.6 * g, r, 0, H + 8 * g));
        int iF5 = c.size();
        // Its mouth (hs below the head, pointing down) with them in it hits the ground where they stood.
        c.add(G.m_82520_(0.0D, p.hs + 0.3D, 0.0D));
        c.add(G.m_82520_(0.0D, -2.0D * s, 0.0D));
        c.add(G.m_82520_(0.0D, -60.0D, 0.0D));
        c.add(G.m_82520_(0.0D, -200.0D, 0.0D));
        for (int i = 0; i < c.size() - 1; i++) {
            Vec3 p0 = c.get(Math.max(0, i - 1));
            Vec3 p1 = c.get(i);
            Vec3 p2 = c.get(i + 1);
            Vec3 p3 = c.get(Math.min(c.size() - 1, i + 2));
            for (int k = 0; k < 8; k++) {
                p.line.add(catmull(p0, p1, p2, p3, k / 8.0D));
            }
        }
        p.line.add(c.get(c.size() - 1));
        p.cum = new double[p.line.size()];
        for (int i = 1; i < p.line.size(); i++) {
            p.cum[i] = p.cum[i - 1] + p.line.get(i).m_82546_(p.line.get(i - 1)).m_82553_();
        }
        p.aE = p.cum[iE * 8];
        p.aF1 = p.cum[iF1 * 8];
        p.aF3 = p.cum[iF3 * 8];
        p.aF5 = p.cum[iF5 * 8];
        p.total = p.cum[p.cum.length - 1];
        p.body = p.aE * 0.97D;
        return p;
    }

    /** Where the head is along the path at this age (-1 = not out yet). */
    double head(float age) {
        if (age < WoodDragon.BURST) {
            return -1.0D;
        }
        if (age < WoodDragon.RISE) {
            double t = (age - WoodDragon.BURST) / (double) (WoodDragon.RISE - WoodDragon.BURST);
            return aE * (1.0D - Math.pow(1.0D - t, 2.2D));
        }
        if (age < WoodDragon.BITE_AT) {
            return aE;
        }
        if (age < WoodDragon.FLY_AT) {
            double t = (age - WoodDragon.BITE_AT) / (double) (WoodDragon.FLY_AT - WoodDragon.BITE_AT);
            return aE + (aF1 - aE) * t * t;
        }
        if (age < WoodDragon.APEX_AT) {
            double t = (age - WoodDragon.FLY_AT) / (double) (WoodDragon.APEX_AT - WoodDragon.FLY_AT);
            return aF1 + (aF3 - aF1) * (1.0D - (1.0D - t) * (1.0D - t));
        }
        if (age < WoodDragon.CRUSH_AT) {
            double t = (age - WoodDragon.APEX_AT) / (double) (WoodDragon.CRUSH_AT - WoodDragon.APEX_AT);
            return aF3 + (aF5 - aF3) * t * t;
        }
        if (age < WoodDragon.SINK_AT) {
            return aF5;
        }
        double t = Math.min(1.0D, (age - WoodDragon.SINK_AT) / (double) (WoodDragon.END - WoodDragon.SINK_AT - 2));
        return Math.min(total, aF5 + (body + 2.0D * s) * (t * t * (3.0D - 2.0D * t)));
    }

    /** The point at arc length a. */
    Vec3 along(double a) {
        if (a <= 0.0D) {
            return line.get(0);
        }
        for (int i = 1; i < line.size(); i++) {
            if (cum[i] >= a) {
                double k = (a - cum[i - 1]) / Math.max(1.0E-6D, cum[i] - cum[i - 1]);
                return line.get(i - 1).m_82549_(line.get(i).m_82546_(line.get(i - 1)).m_82490_(k));
            }
        }
        return line.get(line.size() - 1);
    }

    /** Which way the head faces at arc length a. */
    Vec3 facing(double a) {
        Vec3 v = along(a).m_82546_(along(a - 0.6D * s));
        return v.m_82556_() < 1.0E-6D ? new Vec3(0, 0, 1) : v.m_82541_();
    }

    /** Its mouth at this age: hs ahead of the head. */
    Vec3 mouth(float age) {
        double h = head(age);
        return along(h).m_82549_(facing(h).m_82490_(hs));
    }

    private static Vec3 at(Vec3 T, Vec3 d, double kd, Vec3 r, double kr, double ky) {
        return T.m_82549_(d.m_82490_(kd)).m_82549_(r.m_82490_(kr)).m_82520_(0.0D, ky, 0.0D);
    }

    private static Vec3 catmull(Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, double t) {
        double t2 = t * t;
        double t3 = t2 * t;
        return new Vec3(
                0.5D * (2 * p1.f_82479_ + (-p0.f_82479_ + p2.f_82479_) * t + (2 * p0.f_82479_ - 5 * p1.f_82479_ + 4 * p2.f_82479_ - p3.f_82479_) * t2 + (-p0.f_82479_ + 3 * p1.f_82479_ - 3 * p2.f_82479_ + p3.f_82479_) * t3),
                0.5D * (2 * p1.f_82480_ + (-p0.f_82480_ + p2.f_82480_) * t + (2 * p0.f_82480_ - 5 * p1.f_82480_ + 4 * p2.f_82480_ - p3.f_82480_) * t2 + (-p0.f_82480_ + 3 * p1.f_82480_ - 3 * p2.f_82480_ + p3.f_82480_) * t3),
                0.5D * (2 * p1.f_82481_ + (-p0.f_82481_ + p2.f_82481_) * t + (2 * p0.f_82481_ - 5 * p1.f_82481_ + 4 * p2.f_82481_ - p3.f_82481_) * t2 + (-p0.f_82481_ + 3 * p1.f_82481_ - 3 * p2.f_82481_ + p3.f_82481_) * t3));
    }
}
