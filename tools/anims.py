"""Writes res/assets/ninjatools/taijutsu/ninjatoolsAnimations.java, in Blockbench's "Java, Mojang mappings" export format,
which ShinobiCraft loads from every mod's assets/<modid>/taijutsu/ folder (as ninjatools:<name>).

Each animation is a few key poses. A pose gives rotations in degrees, the way ShinobiCraft's own exports do (model
space: arm xRot -90 = pointing forward, -180 = straight up; right arm yRot + = outward, zRot + = out to the side; body
xRot + = leaning forward, yRot + = right shoulder back). Positions are in pixels, y up. The head and arms aren't
attached to the body in Minecraft's model, so their positions are worked out here from the body's turn and shift,
the same way ShinobiCraft's own animations keep the shoulders on the body.

Run: python3 -I tools/anims.py
"""
import math
import os

PARTS = ["bipedHead", "bipedHeadwear", "bipedBody", "bipedRightArm", "bipedLeftArm", "bipedRightLeg", "bipedLeftLeg"]
# Pivots in model space (y down).
SHOULDER = {"bipedRightArm": (-5.0, 2.0, 0.0), "bipedLeftArm": (5.0, 2.0, 0.0)}


def rot(deg, p):
    """ModelPart rotation (Z * Y * X) of point p."""
    x, y, z = p
    rx, ry, rz = (math.radians(a) for a in deg)
    y, z = y * math.cos(rx) - z * math.sin(rx), y * math.sin(rx) + z * math.cos(rx)
    x, z = x * math.cos(ry) + z * math.sin(ry), -x * math.sin(ry) + z * math.cos(ry)
    x, y = x * math.cos(rz) - y * math.sin(rz), x * math.sin(rz) + y * math.cos(rz)
    return x, y, z


def pose(body=(0, 0, 0), body_pos=(0, 0, 0), right=(0, 0, 0), left=(0, 0, 0), right_pos=(0, 0, 0), left_pos=(0, 0, 0),
         right_leg=(0, 0, 0), left_leg=(0, 0, 0), right_leg_pos=(0, 0, 0), left_leg_pos=(0, 0, 0)):
    """Rotations and positions per part (export coordinates: position y up). The body turns around the hips, not the
    neck (Minecraft's pivot), so leaning forward doesn't pull the torso off the legs."""
    hip = (0.0, 12.0, 0.0)
    h = rot(body, hip)
    body_pos = (body_pos[0] + hip[0] - h[0], body_pos[1] - (hip[1] - h[1]), body_pos[2] + hip[2] - h[2])
    out = {"bipedBody": (body, body_pos), "bipedHead": ((0, 0, 0), body_pos), "bipedHeadwear": ((0, 0, 0), body_pos)}
    for part, r, extra in (("bipedRightArm", right, right_pos), ("bipedLeftArm", left, left_pos)):
        p = SHOULDER[part]
        q = rot(body, p)
        # Model offset (y down) -> export (y up), plus the body's own shift and any extra reach.
        out[part] = (r, (q[0] - p[0] + body_pos[0] + extra[0], -(q[1] - p[1]) + body_pos[1] + extra[1],
                         q[2] - p[2] + body_pos[2] + extra[2]))
    out["bipedRightLeg"] = (right_leg, right_leg_pos)
    out["bipedLeftLeg"] = (left_leg, left_leg_pos)
    return out


def mirror(p):
    """The same pose done with the other side: swap left and right, flip sideways turns."""
    flip_r = lambda r: (r[0], -r[1], -r[2])
    flip_p = lambda v: (-v[0], v[1], v[2])
    swap = {"bipedRightArm": "bipedLeftArm", "bipedLeftArm": "bipedRightArm",
            "bipedRightLeg": "bipedLeftLeg", "bipedLeftLeg": "bipedRightLeg"}
    return {swap.get(k, k): (flip_r(r), flip_p(v)) for k, (r, v) in p.items()}


def fmt(v):
    s = ("%.4f" % v).rstrip("0").rstrip(".")
    if s in ("-0", ""):
        s = "0"
    return s + ".0F" if "." not in s else s + "F"


def export(name, length, keys, looping=False):
    """keys: list of (seconds, pose). Smooth (Catmull-Rom) curves between the poses."""
    lines = ["\tpublic static final AnimationDefinition %s = AnimationDefinition.Builder.withLength(%s)%s"
             % (name, fmt(length), ".looping()" if looping else "")]
    for part in PARTS:
        for target, idx, fn in (("ROTATION", 0, "degreeVec"), ("POSITION", 1, "posVec")):
            if part.startswith("bipedHead") and target == "ROTATION":
                continue  # the head keeps looking where you look
            frames = ["\t\t\tnew Keyframe(%s, KeyframeAnimations.%s(%s), AnimationChannel.Interpolations.CATMULLROM)"
                      % (fmt(t), fn, ", ".join(fmt(c) for c in p[part][idx])) for t, p in keys]
            lines.append("\t\t.addAnimation(\"%s\", new AnimationChannel(AnimationChannel.Targets.%s, \n%s\n\t\t))"
                         % (part, target, ",\n".join(frames)))
    lines.append("\t\t.build();")
    return "\n".join(lines)


# ---- Ultimate / combo uppercut: crouch and coil, then explode upward with the right fist straight to the sky. ----
crouch = pose(body=(28, 35, 0), body_pos=(0, -1.5, 0), right=(35, 10, 12), left=(-75, 25, -10),
              right_leg=(22, 0, 8), left_leg=(-28, 0, -8), left_leg_pos=(0, 0, -1))
rising = pose(body=(-8, -15, 0), body_pos=(0, 0.5, 0), right=(-165, -15, -5), left=(10, 0, -20),
              right_leg=(12, 0, 5), left_leg=(-18, 0, -4))
apex = pose(body=(-18, -25, 0), body_pos=(0, 1.0, 0), right=(-180, -5, 0), right_pos=(0, 1.5, 0), left=(30, 0, -28),
            right_leg=(18, 0, 4), left_leg=(-8, 0, -3))
settle = pose(body=(-8, -12, 0), body_pos=(0, 0.3, 0), right=(-150, -5, 5), left=(15, 0, -15),
              right_leg=(10, 0, 4), left_leg=(-6, 0, -3))
uppercut = [(0.0, crouch), (0.06, crouch), (0.14, rising), (0.22, apex), (0.38, apex), (0.5, settle)]

# ---- Lightning Oppression Horizontal: knife-hand sweeps, right, left, then both arms out wide. ----
chop_cock = pose(body=(8, -35, 0), body_pos=(0, -1.0, 0), right=(-95, -80, -5), right_pos=(1, 0, 0), left=(-55, 25, 0),
                 right_leg=(-5, 0, 12), left_leg=(-20, 0, -12))
chop_hit = pose(body=(12, 5, 0), body_pos=(0, -1.0, -1), right=(-92, 0, 0), right_pos=(0, 0, -2), left=(-35, 10, -5),
                right_leg=(-5, 0, 12), left_leg=(-20, 0, -12))
chop_through = pose(body=(10, 35, 0), body_pos=(0, -1.0, -1), right=(-88, 85, 0), left=(-20, 0, -10),
                    right_leg=(-5, 0, 12), left_leg=(-20, 0, -12))
chop_rest = pose(body=(5, 20, 0), body_pos=(0, -0.5, 0), right=(-60, 50, 5), left=(-30, 10, -5),
                 right_leg=(-3, 0, 8), left_leg=(-12, 0, -8))
chop_right = [(0.0, chop_cock), (0.05, chop_cock), (0.1, chop_hit), (0.16, chop_through), (0.28, chop_through),
              (0.4, chop_rest)]
chop_left = [(t, mirror(p)) for t, p in chop_right]

cross_in = pose(body=(-6, 0, 0), body_pos=(0, 0, 1), right=(-115, -55, 0), left=(-115, 55, 0),
                right_leg=(0, 0, 6), left_leg=(0, 0, -6))
cross_out = pose(body=(18, 0, 0), body_pos=(0, -1.5, -1), right=(-85, 95, 0), left=(-85, -95, 0),
                 right_leg=(-5, 0, 14), left_leg=(-5, 0, -14))
cross_rest = pose(body=(8, 0, 0), body_pos=(0, -0.7, 0), right=(-55, 60, 10), left=(-55, -60, -10),
                  right_leg=(-3, 0, 9), left_leg=(-3, 0, -9))
chop_cross = [(0.0, cross_in), (0.07, cross_in), (0.14, cross_out), (0.3, cross_out), (0.45, cross_rest)]

# ---- Rasengan: draw the ball back at the hip, then drive it in with the whole body behind it. ----
draw = pose(body=(5, 40, 0), right=(-35, 15, 5), right_pos=(0, 0, 1), left=(-60, 20, -10),
            right_leg=(25, 0, 4), left_leg=(-20, 0, -4))
drive = pose(body=(22, -25, 0), body_pos=(0, -1.0, -3), right=(-95, -8, 0), right_pos=(0, 0, -4), left=(30, 0, -25),
             right_leg=(35, 0, 3), left_leg=(-40, 0, -3), left_leg_pos=(0, 0, -2))
grind = pose(body=(25, -28, 0), body_pos=(0, -1.2, -3.5), right=(-97, -10, 0), right_pos=(0, 0, -4.5), left=(35, 0, -28),
             right_leg=(35, 0, 3), left_leg=(-40, 0, -3), left_leg_pos=(0, 0, -2))
recover = pose(body=(10, -10, 0), body_pos=(0, -0.5, -1), right=(-70, -5, 0), left=(5, 0, -12),
               right_leg=(15, 0, 3), left_leg=(-15, 0, -3))
rasengan = [(0.0, draw), (0.04, draw), (0.1, drive), (0.3, grind), (0.45, recover)]

# ---- Running with a Rasengan: leaning in, both arms swept back, the ball trailing low at your side. ----
# Only arms and body: the legs keep Minecraft's own running (walking legs left on). ShinobiCraft refuses looping clips
# on players, so this is one still pose that NinjaCombat.holdPose plays at a crawl for as long as you sprint.
run_pose = pose(body=(24, 0, 0), right=(42, 8, 28), right_pos=(0, -0.5, 0), left=(58, -5, -14))
rasengan_run = [(0.0, run_pose), (0.5, run_pose)]

# ---- Chidori run: leaning low, the Chidori hand trailing down and back by your hip, the other up in guard. ----
# Still pose held while you run (legs keep running).
chidori_run_pose = pose(body=(32, 0, 0), right=(25, 5, 20), right_pos=(0, -1, 0), left=(-50, 20, -10))
chidori_run = [(0.0, chidori_run_pose), (0.5, chidori_run_pose)]

# ---- Chidori impale: arm driven all the way through, held while they're carried on it. ----
impale_pose = pose(body=(25, -20, 0), body_pos=(0, -1.0, -3), right=(-92, -5, 0), right_pos=(0, 0, -5),
                   left=(40, 0, -30), right_leg=(35, 0, 3), left_leg=(-45, 0, -3), left_leg_pos=(0, 0, -2))
chidori_impale = [(0.0, impale_pose), (0.5, impale_pose)]

# ---- Jutsu clash: leaning into it, jutsu arm locked forward, the other hand bracing the wrist, legs braced. ----
push_pose = pose(body=(28, -10, 0), body_pos=(0, -1.5, -2), right=(-95, -12, 0), right_pos=(0, 0, -3),
                 left=(-85, 40, 0), left_pos=(-1, 0, -2), right_leg=(40, 0, 5), left_leg=(-35, 0, -4),
                 left_leg_pos=(0, 0, -1.5))
clash_push = [(0.0, push_pose), (0.5, push_pose)]

# ---- Forming a Rasengan: feet wide, knees bent, one hand under the ball at the stomach, the other shaping it from above. ----
rasengan_form_pose = pose(body=(10, 12, 0), body_pos=(0, -1.5, -1), right=(-52, 22, 0), right_pos=(0, 0, -1),
                          left=(-112, -38, 0), left_pos=(0, -1, -2), right_leg=(-8, 0, 18), left_leg=(-8, 0, -18))
rasengan_form = [(0.0, rasengan_form_pose), (0.5, rasengan_form_pose)]

# ---- Holding a giant Rasengan up over your head with both arms. ----
ball_overhead_pose = pose(body=(-8, 0, 0), right=(-172, -10, 0), left=(-172, 10, 0), right_leg=(12, 0, 6), left_leg=(-18, 0, -6))
ball_overhead = [(0.0, ball_overhead_pose), (0.5, ball_overhead_pose)]

# ---- Dash clash: fists meeting in mid-air, leaning into it, other fist pulled back, legs trailing. ----
fist_clash_pose = pose(body=(24, 8, 0), body_pos=(0, -1, -2), right=(-98, -6, 0), right_pos=(0, 0, -3),
                       left=(30, 0, -18), right_leg=(38, 0, 6), left_leg=(62, 0, -6), left_leg_pos=(0, -1, 1.5))
fist_clash = [(0.0, fist_clash_pose), (0.5, fist_clash_pose)]

# ---- Celestial Air Slice: fan throw (arms crossed at the chest, then flung out wide, kunai flying). ----
fan_legs = dict(right_leg=(0, 0, 10), left_leg=(0, 0, -10))
fan_cock = pose(body=(5, 0, 0), body_pos=(0, -0.5, 0), right=(-80, -50, 0), left=(-80, 50, 0), **fan_legs)
fan_fling = pose(body=(10, 0, 0), right=(-95, 70, 0), left=(-95, -70, 0), **fan_legs)
fan_rest = pose(body=(4, 0, 0), right=(-40, 40, 10), left=(-40, -40, -10), **fan_legs)
kunai_fan_throw = [(0.0, fan_cock), (0.1, fan_cock), (0.2, fan_fling), (0.3, fan_fling), (0.45, fan_rest)]

# ---- Reverse-grip kunai slash: from high across the body, out and down to the side. Left one is the mirror. ----
slash_legs = dict(right_leg=(25, 0, 6), left_leg=(-30, 0, -6))
slash_cock = pose(body=(10, -30, 0), right=(-120, -60, 0), left=(-50, 20, -10), **slash_legs)
slash_mid = pose(body=(14, 0, 0), right=(-90, 0, 0), right_pos=(0, 0, -1.5), left=(-20, 10, -15), **slash_legs)
slash_out = pose(body=(12, 30, 0), right=(-70, 80, 10), left=(20, 0, -20), **slash_legs)
kunai_slash_right = [(0.0, slash_cock), (0.08, slash_mid), (0.15, slash_out), (0.3, slash_out)]
kunai_slash_left = [(t, mirror(p)) for t, p in kunai_slash_right]

# ---- Finish: landed low, kunai arm swept out behind to the side, the other hand down in front. ----
land = pose(body=(30, 15, 0), body_pos=(0, -2, 0), right=(20, 0, 75), left=(-40, 0, -15),
            right_leg=(50, 0, 5), left_leg=(-50, 0, -5))
land_rise = pose(body=(15, 10, 0), body_pos=(0, -1, 0), right=(10, 0, 55), left=(-25, 0, -12),
                 right_leg=(25, 0, 4), left_leg=(-25, 0, -4))
air_slice_finish = [(0.0, land), (0.6, land), (0.8, land_rise)]

# ---- Hidan: standing in the blood circle, arms flung wide and up, leaning back. Held still in the circle. ----
ritual_pose = pose(body=(-12, 0, 0), right=(-20, 0, 110), left=(-20, 0, -110))
jashin_ritual = [(0.0, ritual_pose), (0.5, ritual_pose)]

# ---- Hidan stabbing himself: spike raised high, then driven into his own chest, doubling over. ----
stab_high = pose(body=(-8, 0, 0), right=(-160, -15, 10), left=(-30, 0, -40))
stab_in = pose(body=(22, 0, 0), right=(-70, -60, 0), right_pos=(1, 0, -1), left=(-20, 0, -45))
stab_rest = pose(body=(12, 0, 0), right=(-45, -40, 0), left=(-15, 0, -30))
jashin_stab = [(0.0, stab_high), (0.08, stab_high), (0.15, stab_in), (0.3, stab_in), (0.45, stab_rest)]

# ---- Neji's Gentle Fist stance: low and side-on, the front hand open toward them, the back hand raised. ----
gentle_legs = dict(right_leg=(-25, 0, 12), left_leg=(30, 0, -12))
gentle = pose(body=(8, 35, 0), body_pos=(0, -1.5, 0), right=(-80, 20, 0), left=(-110, -40, -20), **gentle_legs)
gentle_fist_stance = [(0.0, gentle), (0.5, gentle)]

# ---- 64 Palms: two-finger thrusts, the striking arm straight out at a chakra point, the other drawn back. ----
palm_cocked = pose(body=(10, -20, 0), body_pos=(0, -1, 0), right=(-50, 0, 0), right_pos=(0, 0, 1),
                   left=(-85, 0, 0), left_pos=(0, 0, -1.5), **gentle_legs)
palm_out = pose(body=(12, 20, 0), body_pos=(0, -1, 0), right=(-92, 8, 0), right_pos=(0, 0, -2.5),
                left=(-45, 0, 0), left_pos=(0, 0, 1), **gentle_legs)
palm_strike_right = [(0.0, palm_cocked), (0.05, palm_out), (0.15, palm_out)]
palm_strike_left = [(t, mirror(p)) for t, p in palm_strike_right]

# ---- Hiraishin Rasengan: charging the giant ball high above them, then diving down on it. ----
# Still poses held by NinjaCombat.holdPose. Charge: both hands cupped around the ball out in front and low, one knee up.
charge_down_pose = pose(body=(18, 0, 0), body_pos=(0, -0.5, -1), right=(-55, -12, 0), right_pos=(0, 0, -1.5),
                        left=(-55, 12, 0), left_pos=(0, 0, -1.5), right_leg=(-55, 0, 6), left_leg=(12, 0, -4))
rasengan_charge_down = [(0.0, charge_down_pose), (0.5, charge_down_pose)]
# Dive: leaning hard into it, both arms driving the ball down in front, legs trailing back.
dive_pose = pose(body=(40, 0, 0), body_pos=(0, -1.5, -2), right=(-70, -8, 0), right_pos=(0, 0, -3),
                 left=(-70, 8, 0), left_pos=(0, 0, -3), right_leg=(35, 0, 6), left_leg=(20, 0, -6))
rasengan_dive = [(0.0, dive_pose), (0.5, dive_pose)]

# ---- Parent and Child Rasengan (the user's ref: Minato and Naruto, one ball between them). "_right" = the inner hand is
# the right one (you're on the left). Merge: braced, turned in, the right hand out on the ball, the left swept back.
pc_merge_pose = pose(body=(12, -25, 0), body_pos=(0, -0.8, 0), right=(-78, -42, 0), right_pos=(0, 0, -2.5),
                     left=(40, 0, -30), right_leg=(-22, 0, 10), left_leg=(18, 0, -12))
pc_merge_right = [(0.0, pc_merge_pose), (0.5, pc_merge_pose)]
pc_merge_left = [(t, mirror(p)) for t, p in pc_merge_right]
# Dive: leaning hard in, the right hand reaching down-forward onto the ball, the left flung up and back, the right
# knee driving forward and the left leg trailing.
pc_dive_pose = pose(body=(85, -10, 0), body_pos=(0, -4, -4), right=(-75, -20, 0), right_pos=(0, 0, -5),
                    left=(70, 0, -25), right_leg=(80, 0, 4), left_leg=(95, 0, -8))
pc_dive_right = [(0.0, pc_dive_pose), (0.5, pc_dive_pose)]
pc_dive_left = [(t, mirror(p)) for t, p in pc_dive_right]

# ---- Flying Thunder God Rasengan (user gif 2026-11-14, Minato vs Obito): above and behind, driving the Rasengan DOWN
# into their back. Candidates for a pick sheet (arms/legs are in model space: (0,0,0) arm = pointing straight down).
ftg_dive_a = pc_dive_pose  # the superman dive (Parent and Child's, user-approved there)
ftg_dive_b = pose(body=(175, 0, 0), body_pos=(0, 0, 0), right=(-8, 0, 0), right_pos=(0, 0, 0),
                  left=(-10, 0, -100), right_leg=(178, 0, 8), left_leg=(165, 0, -10))
ftg_dive_c = pose(body=(130, 0, 0), body_pos=(0, 0, 0), right=(-35, -6, 0), right_pos=(0, 0, -1),
                  left=(35, 0, -70), right_leg=(150, 0, 6), left_leg=(118, 0, -8))
ftg_dive_d = dive_pose  # the two-handed Rasengan dive (Heavenly Drill / Sage Big Ball)
# User picked B (2026-11-14). SC never turns a clip's head, so B is built UPRIGHT (right arm straight up holding the ball,
# left arm out, legs straight) and FtgClient flips the whole model upside down on screen: identical to B, head included.
ftg_handstand_pose = pose(body=(-4, 0, 0), right=(-178, 0, 4), left=(-10, 0, -100), right_leg=(-4, 0, 4), left_leg=(6, 0, -6))
ftg_handstand = [(0.0, ftg_handstand_pose), (0.5, ftg_handstand_pose)]

# ---- Six Paths Seal: Naruto's right palm (sun) and Sasuke's left (moon) pressed into the target together. ----
# Still poses held by NinjaCombat.holdPose: lunging in, striking arm straight out, the other swept back.
seal_palm_pose = pose(body=(14, 22, 0), body_pos=(0, -1, -1), right=(-90, 6, 0), right_pos=(0, 0, -3),
                      left=(35, 0, -18), left_pos=(0, 0, 1), right_leg=(-32, 0, 4), left_leg=(28, 0, -4))
seal_palm_right = [(0.0, seal_palm_pose), (0.5, seal_palm_pose)]
seal_palm_left = [(t, mirror(p)) for t, p in seal_palm_right]

# ---- K.O.: downed, lying face down (the swimming pose lays the body flat, so "up" here is forward along the ground).
# Still: one arm reaching out ahead, the other propped by the head, legs limp.
downed_pose = pose(right=(-168, 6, 8), left=(-125, -8, -28), right_leg=(6, 0, 10), left_leg=(-4, 0, -8))
downed = [(0.0, downed_pose), (0.5, downed_pose)]
# Crawling: the arms take turns reaching ahead and dragging you along, the legs scrape behind.
crawl_a = pose(right=(-172, 6, 6), left=(-105, -6, -22), right_leg=(8, 0, 8), left_leg=(-6, 0, -6))
crawl_b = pose(right=(-105, 6, 22), left=(-172, -6, -6), right_leg=(-6, 0, 8), left_leg=(8, 0, -6))
downed_crawl = [(0.0, crawl_a), (0.5, crawl_b), (1.0, crawl_a)]

# ---- Gut punched: doubled over a fist in the stomach, hips thrown back, both arms clutching the gut, staggering. ----
# Still pose held by NinjaCombat.holdPose on whoever takes Baryon Rasengan's opening punch.
gut_punched_pose = pose(body=(42, 0, 0), body_pos=(0, -1.5, 2.0), right=(-38, -35, 10), right_pos=(0, 0, 1),
                        left=(-42, 35, -10), left_pos=(0, 0, 1), right_leg=(-14, 0, 5), left_leg=(18, 0, -5),
                        left_leg_pos=(0, 0, 1))
gut_punched = [(0.0, gut_punched_pose), (0.5, gut_punched_pose)]

# ---- Parry (3rd Strike): a sharp forearm swat out to the side, weight back, then back to ready. ----
parry_ready = pose(body=(4, 0, 0), right=(-60, -20, 0), left=(-50, 20, 0), right_leg=(-6, 0, 4), left_leg=(8, 0, -4))
parry_swat = pose(body=(-6, 18, 0), body_pos=(0, -0.4, 1), right=(-115, 40, 25), left=(-45, 20, -10),
                  right_leg=(-10, 0, 6), left_leg=(12, 0, -6))
parry_hold = pose(body=(-4, 14, 0), body_pos=(0, -0.3, 0.8), right=(-108, 32, 20), left=(-48, 20, -8),
                  right_leg=(-8, 0, 5), left_leg=(10, 0, -5))
parry = [(0.0, parry_ready), (0.04, parry_swat), (0.2, parry_hold), (0.35, parry_ready)]

# ---- Parried: the attack is knocked aside, arm flung out, body twisted and leaning back. ----
parried_pose = pose(body=(-14, -25, 0), body_pos=(0, 0, 1.5), right=(-40, 60, 70), left=(20, 0, -35),
                    right_leg=(-14, 0, 6), left_leg=(10, 0, -6))
parried = [(0.0, parried_pose), (0.4, parried_pose), (0.5, pose())]

# ---- Dynamic Entry: flying feet first, the kicking leg straight out in front, the other tucked, arms back. ----
flying_kick_pose = pose(body=(-35, 0, 0), body_pos=(0, 0, 1.5), right=(30, 0, 25), left=(25, 0, -30),
                        right_leg=(-95, 0, 0), right_leg_pos=(0, 0, 0), left_leg=(-20, 0, 0), left_leg_pos=(0, 2, 2))
flying_kick = [(0.0, flying_kick_pose), (0.5, flying_kick_pose)]

# ---- Air Throw: catch them by the collar, heave them up over your head, then hurl them forward with everything. ----
grab_catch = pose(body=(10, 0, 0), right=(-95, 10, 0), left=(-95, -10, 0), right_leg=(-15, 0, 4), left_leg=(15, 0, -4))
grab_heave = pose(body=(-22, 0, 0), body_pos=(0, 0, 1), right=(-172, 15, 0), left=(-172, -15, 0),
                  right_leg=(-25, 0, 5), left_leg=(18, 0, -5))
air_grab = [(0.0, grab_catch), (0.08, grab_catch), (0.35, grab_heave), (0.45, grab_heave)]
hurl = pose(body=(32, 0, 0), body_pos=(0, -1.0, -1.5), right=(-45, 10, 0), left=(-45, -10, 0),
            right_leg=(-30, 0, 4), left_leg=(28, 0, -4))
hurl_rest = pose(body=(12, 0, 0), body_pos=(0, -0.4, -0.5), right=(-30, 10, 8), left=(-30, -10, -8),
                 right_leg=(-12, 0, 3), left_leg=(12, 0, -3))
air_throw = [(0.0, grab_heave), (0.08, hurl), (0.25, hurl), (0.4, hurl_rest)]

# ---- Air Chase: heel raised high over them, then the axe kick slams down. ----
axe_up = pose(body=(-25, 0, 0), right=(-40, 0, 60), left=(-40, 0, -60), right_leg=(-165, 0, 0), left_leg=(15, 0, 0))
axe_down = pose(body=(28, 0, 0), body_pos=(0, -0.5, -1), right=(25, 0, 45), left=(25, 0, -45), right_leg=(-5, 0, 0),
                left_leg=(-20, 0, 0))
axe_kick = [(0.0, axe_up), (0.25, axe_up), (0.32, axe_down), (0.5, axe_down)]

# ---- Air Chase finish: one-leg stomp. The right leg lifts high in front, body leaning back, arms out for balance,
# then slams straight down under you with the body driving forward over it. ----
stomp_up = pose(body=(-14, 0, 0), right=(-35, 0, 55), left=(-35, 0, -55), right_leg=(-115, 0, 4), left_leg=(12, 0, -3))
stomp_down = pose(body=(22, 0, 0), body_pos=(0, -0.6, -1), right=(30, 0, 30), left=(30, 0, -30), right_leg=(5, 0, 2),
                  left_leg=(22, 0, -3))
stomp = [(0.0, stomp_up), (0.25, stomp_up), (0.31, stomp_down), (1.0, stomp_down)]

# ---- Ground grab: both hands on their collar, held. Throw: twist the hips and sling them across, arms following. ----
grab_hold = [(0.0, grab_catch), (0.5, grab_catch)]
throw_wind = pose(body=(5, 35, 0), right=(-90, 45, 0), left=(-90, 25, 0), right_leg=(-10, 0, 4), left_leg=(15, 0, -4))
throw_sling = pose(body=(20, -45, 0), body_pos=(0, -0.6, -0.5), right=(-70, -60, 0), left=(-60, -75, 0),
                   right_leg=(-25, 0, 6), left_leg=(25, 0, -6))
throw_rest = pose(body=(8, -20, 0), right=(-35, -25, 10), left=(-30, -35, -10), right_leg=(-10, 0, 3), left_leg=(10, 0, -3))
grab_throw = [(0.0, grab_catch), (0.06, throw_wind), (0.14, throw_sling), (0.28, throw_sling), (0.45, throw_rest)]

# ---- Leaf Gale: sliding in low, leaning way back on the left hand, the right leg shooting out in front. ----
slide_pose = pose(body=(-48, 0, 0), body_pos=(0, -4.0, 2.5), right=(-30, 0, 25), left=(40, 0, -20),
                  right_leg=(-82, 0, 4), left_leg=(-55, 0, -10), right_leg_pos=(0, -1.5, 0), left_leg_pos=(0, -2.5, 1))
slide_kick = [(0.0, slide_pose), (0.5, slide_pose)]

# ---- Leaf Rising Wind: a crouch, then the right leg sweeps straight up past your head, body leaning back. ----
rise_crouch = pose(body=(20, 0, 0), body_pos=(0, -1.5, 0), right=(-40, 0, 20), left=(-40, 0, -20), right_leg=(25, 0, 2),
                   left_leg=(-20, 0, -2))
rise_kick = pose(body=(-25, 0, 0), right=(20, 0, 50), left=(20, 0, -50), right_leg=(-170, 0, 0), left_leg=(12, 0, -2))
rising_kick = [(0.0, rise_crouch), (0.06, rise_crouch), (0.14, rise_kick), (0.32, rise_kick), (0.5, pose())]

# ---- Wall kick: one leg shoves back off the wall, arms swing up, then you tuck and fly. ----
wall_push = pose(body=(18, 0, 0), right=(-150, 0, 20), left=(-150, 0, -20), right_leg=(60, 0, 2), left_leg=(-55, 0, -2))
wall_tuck = pose(body=(-8, 0, 0), right=(-40, 0, 40), left=(-40, 0, -40), right_leg=(-45, 0, 3), left_leg=(-75, 0, -3))
wall_kick = [(0.0, wall_push), (0.12, wall_push), (0.28, wall_tuck), (0.45, pose())]

# ---- Leaf Tornado: one full turn of a helicopter kick. Torso, arms and both legs go round together (the head keeps
# looking ahead): arms out to the sides, the kicking leg straight out level, the other tucked. X -90 then Y turns a limb
# into a level line that sweeps round; the body's Y turn carries the shoulders the same way. ----
def tornado_at(turn):
    return pose(body=(-12, turn, 0), right=(-90, turn + 90, 0), left=(-90, turn - 90, 0),
                right_leg=(-88, turn + 70, 0), left_leg=(-35, turn - 10, 0), left_leg_pos=(0, 1.5, 0))


tornado_spin = [(i * 0.0625, tornado_at(i * 90)) for i in range(5)]

# ---- True Dragon Rise: the gut punch held (fist buried in their stomach, leaning in), then that same arm ripping
# straight up from the gut into their chin. ----
gut_hold_pose = pose(body=(22, -15, 0), body_pos=(0, -1.2, -1), right=(-75, -10, 0), right_pos=(0, 0, -2.5),
                     left=(-45, 25, -10), right_leg=(-28, 0, 4), left_leg=(22, 0, -4))
gut_hold = [(0.0, gut_hold_pose), (0.5, gut_hold_pose)]
chin_up = pose(body=(-6, -10, 0), body_pos=(0, 0.3, -0.5), right=(-155, -10, 0), right_pos=(0, 1, -1.5),
               left=(-30, 20, -12), right_leg=(-20, 0, 4), left_leg=(15, 0, -4))
chin_punch = [(0.0, gut_hold_pose), (0.1, chin_up), (0.3, chin_up)]

# ---- Toad Sage idle: arms crossed over the chest, feet apart (Naruto's Sage Mode stance). Both forearms point
# forward and in, one a little above the other so they cross instead of clipping. ----
arms_crossed_pose = pose(body=(-2, 0, 0), right=(-82, -42, 0), right_pos=(0, 0.3, 0), left=(-74, 42, 0), left_pos=(0, -0.3, 0),
                         right_leg=(0, 0, 7), left_leg=(0, 0, -7))
arms_crossed = [(0.0, arms_crossed_pose), (0.5, arms_crossed_pose)]

# ---- Sand Coffin Funeral (Shukaku): your arm out at them, hand open (the coffin), then the hand rises and clenches
# (the funeral); them bound in the coffin, arms tight at their sides, legs together. ----
sand_reach_pose = pose(body=(-4, -12, 0), right=(-88, -8, 0), left=(8, 0, -10), right_leg=(-6, 0, 5), left_leg=(8, 0, -5))
sand_reach = [(0.0, sand_reach_pose), (0.5, sand_reach_pose)]
sand_clench_up = pose(body=(-8, -12, 0), right=(-128, -8, 0), right_pos=(0, 0.6, 0), left=(10, 0, -12), right_leg=(-6, 0, 5),
                      left_leg=(8, 0, -5))
sand_clench_down = pose(body=(6, -12, 0), right=(-100, -8, 0), right_pos=(0, 0, -0.6), left=(10, 0, -12), right_leg=(-6, 0, 5),
                        left_leg=(8, 0, -5))
sand_clench = [(0.0, sand_reach_pose), (0.25, sand_clench_up), (0.55, sand_clench_up), (0.65, sand_clench_down), (1.4, sand_clench_down)]
sand_bound_pose = pose(right=(0, 0, 4), left=(0, 0, -4), right_leg=(0, 0, -1), left_leg=(0, 0, 1))
sand_bound = [(0.0, sand_bound_pose), (0.5, sand_bound_pose)]

# ---- Great Water Spiral (Isobu): both arms raised high, palms up, as if lifting the water. ----
water_raise_pose = pose(body=(-8, 0, 0), right=(-165, 0, 18), left=(-165, 0, -18), right_leg=(-4, 0, 6), left_leg=(4, 0, -6))
water_raise = [(0.0, water_raise_pose), (0.5, water_raise_pose)]

# ---- Blue Flame Cat Pounce (Matatabi): a big claw swipe (high and out, raked down across), then the pounce. ----
cat_claw_up = pose(body=(-6, 22, 0), right=(-165, 20, 30), left=(-20, 0, -12), right_leg=(-6, 0, 6), left_leg=(8, 0, -4))
cat_claw_down = pose(body=(14, -24, 0), right=(-40, -30, -14), left=(10, 0, -14), right_leg=(-10, 0, 6), left_leg=(10, 0, -4))
cat_claw_right = [(0.0, cat_claw_up), (0.12, cat_claw_up), (0.22, cat_claw_down), (0.6, cat_claw_down)]
cat_claw_left = [(t, mirror(p)) for t, p in cat_claw_right]
cat_pounce_pose = pose(body=(45, 0, 0), right=(-140, 0, 14), left=(-140, 0, -14), right_leg=(35, 0, 4), left_leg=(25, 0, -4))
cat_pounce = [(0.0, cat_pounce_pose), (0.5, cat_pounce_pose)]

# ---- Great Volcano (Son Goku): both fists raised high, then driven down into the ground. ----
lava_slam_up = pose(body=(-12, 0, 0), right=(-172, 0, 12), left=(-172, 0, -12), right_leg=(-6, 0, 8), left_leg=(6, 0, -8))
lava_slam_down = pose(body=(42, 0, 0), right=(-28, 0, 10), left=(-28, 0, -10), right_leg=(-24, 0, 12), left_leg=(18, 0, -12))
lava_slam = [(0.0, lava_slam_up), (0.18, lava_slam_up), (0.3, lava_slam_down), (1.0, lava_slam_down)]

# ---- Boil Ram (Kokuo): head down, leaning hard into the charge, arms swept back. ----
ram_charge_pose = pose(body=(38, 0, 0), right=(42, 0, 22), left=(42, 0, -22), right_leg=(-30, 0, 4), left_leg=(28, 0, -4))
ram_charge = [(0.0, ram_charge_pose), (0.5, ram_charge_pose)]

# The chakra dash (Storm games): leaning hard forward, both arms swept back, a long stride.
chakra_dash_pose = pose(body=(42, 0, 0), right=(68, 0, 12), left=(68, 0, -12), right_leg=(-38, 0, 2), left_leg=(28, 0, -2))
chakra_dash = [(0.0, chakra_dash_pose), (0.5, chakra_dash_pose)]

# ---- Pursuit sky run (4.259): one stride per air step, legs alternate. ----
sky_step_r = pose(body=(24, 0, 0), right=(48, 0, 8), left=(-58, 0, -8), right_leg=(-68, 0, 3), left_leg=(40, 0, -3))
sky_step_l = mirror(sky_step_r)
sky_step_right = [(0.0, sky_step_r), (0.5, sky_step_r)]
sky_step_left = [(0.0, sky_step_l), (0.5, sky_step_l)]

# name, seconds, key poses, loops, legs posed by the animation (else Minecraft's walking legs)
# ---- Approved Leaf kick rework (4.248): the renderer turns the whole posed body, camera independent. ----
leaf_guard = pose(body=(-8, 0, 0), right=(-60, -10, 20), left=(-55, 10, -20), right_leg=(-35, 0, -8), left_leg=(-25, 0, 8))
leaf_spin = pose(body=(-9, 0, 8), right=(-65, -15, 18), left=(-58, 12, -25), right_leg=(-92, 0, -8), left_leg=(-38, 0, 10), left_leg_pos=(0, 1, 0))
leaf_low = pose(body=(15, -12, 10), right=(-60, -10, 30), left=(-85, 20, -20), right_leg=(-50, 0, -12), left_leg=(-20, 0, 8))
leaf_high = pose(body=(-22, 10, 12), right=(-40, -20, 45), left=(-75, 20, -20), right_leg=(-133, -5, -8), left_leg=(-25, 0, 10))
leaf_tornado_v2 = [(0, leaf_guard), (.10, leaf_spin), (.70, leaf_spin), (.90, leaf_guard)]
leaf_hurricane_v2 = [(0, leaf_guard), (.10, leaf_low), (.15, leaf_low), (.30, leaf_high), (.35, leaf_high), (.60, leaf_guard)]

# ---- Leaf Iron Grip: left hand on their throat (arm straight out at neck height), the right fist hammering the gut,
# then the choke lets go and everything goes into a rising straight. Held: hanging by the throat, clawing at the arm. ----
# Punches are straight pistons at stomach height: the arm stays level (pitch ~-72, aimed in at their middle), the fist
# pulls back (position +z) and drives forward (-z) with the right shoulder turning in. (4.301.0's arm swung up from the
# hip in a short vertical pump, user: looked obscene.)
grip_cock = pose(body=(6, -14, 0), left=(-104, -4, 0), left_pos=(0, 0, -1), right=(-72, 10, 0), right_pos=(0, 0, 3),
                 right_leg=(-14, 0, 4), left_leg=(16, 0, -4))
grip_choke = grip_cock
grip_jab_low = pose(body=(10, 16, 0), body_pos=(0, 0, -0.5), left=(-104, -6, 0), left_pos=(0, 0, -1),
                    right=(-70, 14, 0), right_pos=(0, 0, -2.5), right_leg=(-16, 0, 4), left_leg=(18, 0, -4))
grip_jab_mid = pose(body=(8, 12, 0), body_pos=(0, 0, -0.3), left=(-104, -5, 0), left_pos=(0, 0, -1),
                    right=(-80, 12, 0), right_pos=(0, 0, -2.5), right_leg=(-15, 0, 4), left_leg=(17, 0, -4))
grip_finish_pose = pose(body=(14, 30, 0), body_pos=(0, -0.5, -1.5), left=(-30, -20, -10), right=(-100, 25, 0),
                        right_pos=(0, 0, -2.5), right_leg=(-28, 0, 4), left_leg=(26, 0, -4))
grip_rest = pose(body=(6, 15, 0), body_pos=(0, -0.2, -0.5), left=(-25, -10, -8), right=(-60, 15, 0),
                 right_leg=(-12, 0, 3), left_leg=(12, 0, -3))
iron_grip_choke = [(0.0, grip_choke), (0.5, grip_choke)]
iron_grip_jab = [(0.0, grip_choke), (0.05, grip_jab_low), (0.15, grip_choke)]
iron_grip_jab2 = [(0.0, grip_choke), (0.05, grip_jab_mid), (0.15, grip_choke)]
iron_grip_finish = [(0.0, grip_choke), (0.06, grip_finish_pose), (0.3, grip_finish_pose), (0.5, grip_rest)]
grip_held_pose = pose(body=(-8, 0, 0), right=(-115, -20, 0), left=(-115, 20, 0), right_leg=(-12, 0, 3), left_leg=(10, 0, -3))
iron_grip_held = [(0.0, grip_held_pose), (0.5, grip_held_pose)]

# ---- Crumple Blow (4.306.0): a short low hook dug into the stomach; the target folds and drops to one knee. ----
# You: weight down and forward, right shoulder turning in, fist driven in at belly height, left hand up as a guard.
crumple_cock = pose(body=(10, -22, 0), body_pos=(0, -0.6, 0), right=(-48, 18, 8), right_pos=(0, 0, 2), left=(-95, 18, -8),
                    right_leg=(-18, 0, 4), left_leg=(16, 0, -4))
crumple_hit = pose(body=(22, 24, 0), body_pos=(0, -1.2, -1.2), right=(-68, 12, 0), right_pos=(0, 0, -3), left=(-100, 20, -10),
                   right_leg=(-26, 0, 4), left_leg=(22, 0, -4))
crumple_recover = pose(body=(8, 10, 0), body_pos=(0, -0.4, -0.4), right=(-55, 10, 4), left=(-80, 16, -8),
                       right_leg=(-12, 0, 3), left_leg=(12, 0, -3))
crumple_blow = [(0.0, crumple_cock), (0.07, crumple_hit), (0.25, crumple_hit), (0.45, crumple_recover)]
# Them: doubled over the fist first, then sink down onto the left knee (the left leg goes into the ground = the knee
# rests on it, the right thigh comes forward level), hunched, both arms wrapped round the stomach. Holds until the
# crumple ends (NinjaCombat stops it early when they get hit again).
crumple_fold = gut_punched_pose
crumple_down = pose(body=(48, 0, 0), body_pos=(0, -6.0, 1.0), right=(-30, -30, 10), right_pos=(0, 0, 1),
                    left=(-34, 30, -10), left_pos=(0, 0, 1), right_leg=(-80, 0, 6), left_leg=(12, 0, -4),
                    right_leg_pos=(0, -6.0, 0), left_leg_pos=(0, -6.0, 0))
crumple = [(0.0, crumple_fold), (0.3, crumple_down), (1.8, crumple_down)]

ANIMS = [("sky_step_right", 0.5, sky_step_right, False, True), ("sky_step_left", 0.5, sky_step_left, False, True), ("leaf_tornado_v2", .9, leaf_tornado_v2, False, True), ("leaf_hurricane_v2", .6, leaf_hurricane_v2, False, True), ("ult_uppercut", 0.5, uppercut, False, True), ("lightning_chop_right", 0.4, chop_right, False, True),
         ("lightning_chop_left", 0.4, chop_left, False, True), ("gentle_fist_stance", 0.5, gentle_fist_stance, False, True),
         ("palm_strike_right", 0.15, palm_strike_right, False, True), ("palm_strike_left", 0.15, palm_strike_left, False, True), ("lightning_chop_cross", 0.45, chop_cross, False, True),
         ("rasengan_thrust", 0.45, rasengan, False, True), ("rasengan_run", 0.5, rasengan_run, False, False),
         ("chidori_run", 0.5, chidori_run, False, False), ("chidori_impale", 0.5, chidori_impale, False, True),
         ("clash_push", 0.5, clash_push, False, True),
         ("fist_clash", 0.5, fist_clash, False, True),
         ("ball_overhead", 0.5, ball_overhead, False, True),
         ("rasengan_form", 0.5, rasengan_form, False, True),
         ("kunai_fan_throw", 0.45, kunai_fan_throw, False, True), ("kunai_slash_right", 0.3, kunai_slash_right, False, True),
         ("kunai_slash_left", 0.3, kunai_slash_left, False, True), ("air_slice_finish", 0.8, air_slice_finish, False, True),
         ("jashin_ritual", 0.5, jashin_ritual, False, False), ("jashin_stab", 0.45, jashin_stab, False, False),
         ("rasengan_charge_down", 0.5, rasengan_charge_down, False, True), ("rasengan_dive", 0.5, rasengan_dive, False, True),
         ("seal_palm_right", 0.5, seal_palm_right, False, True), ("seal_palm_left", 0.5, seal_palm_left, False, True),
         ("downed", 0.5, downed, False, True), ("downed_crawl", 1.0, downed_crawl, False, True),
         ("gut_punched", 0.5, gut_punched, False, True),
         ("parry", 0.35, parry, False, True), ("parried", 0.5, parried, False, True),
         ("flying_kick", 0.5, flying_kick, False, True),
         ("air_grab", 0.45, air_grab, False, True), ("air_throw", 0.4, air_throw, False, True),
         ("axe_kick", 0.5, axe_kick, False, True), ("stomp", 1.0, stomp, False, True),
         ("grab_hold", 0.5, grab_hold, False, True), ("grab_throw", 0.45, grab_throw, False, True),
         ("slide_kick", 0.5, slide_kick, False, True), ("rising_kick", 0.5, rising_kick, False, True),
         ("wall_kick", 0.45, wall_kick, False, True),
         ("tornado_spin", 0.25, tornado_spin, False, True),
         ("gut_hold", 0.5, gut_hold, False, True), ("chin_punch", 0.3, chin_punch, False, True),
         ("arms_crossed", 0.5, arms_crossed, False, True),
         ("sand_reach", 0.5, sand_reach, False, True), ("sand_clench", 1.4, sand_clench, False, True),
         ("sand_bound", 0.5, sand_bound, False, True), ("water_raise", 0.5, water_raise, False, True),
         ("cat_claw_right", 0.6, cat_claw_right, False, True), ("cat_claw_left", 0.6, cat_claw_left, False, True),
         ("cat_pounce", 0.5, cat_pounce, False, True),
         ("lava_slam", 1.0, lava_slam, False, True),
         ("ram_charge", 0.5, ram_charge, False, True),
         ("chakra_dash", 0.5, chakra_dash, False, True),
         ("pc_merge_right", 0.5, pc_merge_right, False, True), ("pc_merge_left", 0.5, pc_merge_left, False, True),
         ("pc_dive_right", 0.5, pc_dive_right, False, True), ("pc_dive_left", 0.5, pc_dive_left, False, True),
         ("ftg_handstand", 0.5, ftg_handstand, False, True),
         ("iron_grip_choke", 0.5, iron_grip_choke, False, True), ("iron_grip_jab", 0.15, iron_grip_jab, False, True),
         ("iron_grip_jab2", 0.15, iron_grip_jab2, False, True), ("iron_grip_finish", 0.5, iron_grip_finish, False, True),
         ("iron_grip_held", 0.5, iron_grip_held, False, True),
         ("crumple_blow", 0.45, crumple_blow, False, True), ("crumple", 1.8, crumple, False, True)]

if __name__ == "__main__":
    here = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    out = os.path.join(here, "res", "assets", "ninjatools", "taijutsu", "ninjatoolsAnimations.java")
    os.makedirs(os.path.dirname(out), exist_ok=True)
    body = "\n\n".join(export(n, l, k, loop) for n, l, k, loop, _ in ANIMS)
    # Clips copied in by hand (ShinobiCraft's Susanoo sword swings) aren't made here: keep them.
    if os.path.exists(out):
        import re
        made = {n for n, *_ in ANIMS}
        for m in re.finditer(r"\tpublic static final AnimationDefinition (\w+) = .*?\.build\(\);", open(out).read(), re.S):
            if m.group(1) not in made:
                body += "\n\n" + m.group(0)
    for n, _, _, _, legs in ANIMS:
        props = os.path.join(os.path.dirname(out), n + ".properties")
        if legs:
            with open(props, "w") as f:
                f.write("walkingRight=false\nwalkingLeft=false\n")
        elif os.path.exists(props):
            os.remove(props)
    with open(out, "w") as f:
        f.write("// Save this class in your mod and generate all required imports\n\n/**\n * Made with Blockbench 5.2.1\n"
                " * Exported for Minecraft version 1.19 or later with Mojang mappings\n * @author Ninjatools\n */\n"
                "public class NinjatoolsAnimations {\n" + body + "\n}\n")
    print(out)
