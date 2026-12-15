package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Draws the Ten Tails host's forms (TenTailsForms) the way the preview the user OK'd did (tools/preview/
 * ten_tails_forms.py, 2026-11-16), out of ShinobiCraft's own parts:
 * - body: ModelSixPathRobe; stages 1-2 its bare torso with cracks (tt_body.png, from madara_jinchuriki.png), stage 1 with
 *   its bone spikes x1.3, stage 3 its robe with SC's own texture;
 * - head: ModelDojutsu with SC's pale Rinne Sharingan head: two Rinnegans (stages 1-2 without the closed third eye,
 *   tt_head1/2.png), stage 3 its Rinne Sharingan third eye and two even horns (the long horn mirrored); no hair (the
 *   player's own), no crown band;
 * - pale cracked arms/legs (tt_skin.png over the player model, inflated 0.3), stage 3 black arms;
 * - ours: ragged skirt (1 dark purple, 2 black), stage 2 magatama necklace, Truth-Seeking Orbs behind the back (2: 6, 3: 9).
 * No staffs (ShinobiCraft has its Sage Staff). While a stage is on, ShinobiCraft's Rinne Sharingan robe / helmet are
 * taken out of this client's copy of the armor while the player is drawn (as liftScSage does for the Kurama cloak).
 *
 * Also the stage 2 -> 3 PILLAR (tools/preview/stage3_pillar_preview.py): white core, black rim, dark halo, black
 * lightning (ChidoriLook's), black flames at the base, a dust ring; see-through on the caster's own camera.
 *
 * SRG names: m_102872_ copyPropertiesTo, m_104299_ translateAndRotate, m_104301_ render, f_104207_ visible, f_233556_
 * skipDraw, m_171324_ getChild, m_171564_ bakeRoot, m_171565_ LayerDefinition.create, m_7695_ renderToBuffer, f_102808_
 * head, f_102809_ hat, f_102810_ body, f_102811_/f_102812_ right/left arm, f_102813_/f_102814_ right/left leg,
 * m_85836_/m_85849_ push/pop, m_85837_ translate, m_85841_ scale, m_85850_ last, m_252922_ pose, m_252943_ normal,
 * m_5954_ vertex(all), m_6299_ getBuffer, m_110473_ entityCutoutNoCull, m_110502_ lightning, m_269166_ debugQuads,
 * f_35975_ Inventory.armor, m_150109_ getInventory, m_19879_ getId, f_91073_ level, m_46467_ getGameTime.
 */
final class TenTailsLook {
    private static final ResourceLocation TT_BODY = new ResourceLocation("ninjatools", "textures/entity/tt_body.png");
    /** Stage 2: the same body with ShinobiCraft's magatama painted across the chest (the necklace; the cubes were "teeth"). */
    private static final ResourceLocation TT_BODY2 = new ResourceLocation("ninjatools", "textures/entity/tt_body2.png");
    private static final ResourceLocation TT_SKIN = new ResourceLocation("ninjatools", "textures/entity/tt_skin.png");
    private static final ResourceLocation TT_HEAD1 = new ResourceLocation("ninjatools", "textures/entity/tt_head1.png");
    private static final ResourceLocation TT_HEAD2 = new ResourceLocation("ninjatools", "textures/entity/tt_head2.png");
    private static final ResourceLocation TT_SKIRT = new ResourceLocation("ninjatools", "textures/entity/tt_skirt.png");
    private static final ResourceLocation TT_WHITE = new ResourceLocation("ninjatools", "textures/entity/tt_white.png");
    private static final ResourceLocation SC_ROBE = new ResourceLocation("narutomod", "textures/madara_jinchuriki.png");
    private static final ResourceLocation SC_HEAD = new ResourceLocation("narutomod", "textures/rinnesharinganhelmet.png");
    private static final int TIMEOUT = 120;
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/tentails");

    /** entity id -> {stage, client tick last heard}. */
    private static final Map<Integer, int[]> STAGES = new HashMap<>();
    private static int ticks;

    private static boolean tried;
    private static net.narutomod.client.model.ModelSixPathRobe robe;
    private static net.narutomod.client.model.ModelDojutsu dojutsu;
    private static PlayerModel<AbstractClientPlayer> skinWide, skinSlim;
    private static Field slimField;

    private TenTailsLook() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, TickEvent.ClientTickEvent.class, e -> {
            if (e.phase == TickEvent.Phase.END) {
                ticks++;
            }
        });
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, TenTailsLook::onRender);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, net.minecraftforge.client.event.RenderGuiEvent.Post.class, TenTailsLook::onGui);
    }

    static void stage(int id, int s) {
        if (s <= 0) {
            STAGES.remove(id);
        } else {
            STAGES.put(id, new int[]{s, ticks});
        }
    }

    static int stageOf(Player p) {
        int[] v = STAGES.get(p.m_19879_());
        if (v == null) {
            return 0;
        }
        if (ticks - v[1] > TIMEOUT) {
            STAGES.remove(p.m_19879_());
            return 0;
        }
        return v[0];
    }

    // ---- ShinobiCraft's Rinne Sharingan look taken off while a form is drawn --------------------------

    private static final ItemStack[] STASHED = new ItemStack[4];
    private static NonNullList<ItemStack> stashedFrom;

    static void hideSc(Player player) {
        restoreSc();
        if (stageOf(player) <= 0) {
            return;
        }
        NonNullList<ItemStack> armor = player.m_150109_().f_35975_;
        for (int slot = 1; slot <= 3; slot++) {
            ItemStack s = armor.get(slot);
            boolean sc = slot == 3 ? s.m_41720_() instanceof net.narutomod.item.ItemDojutsu.Base
                    : s.m_41720_() instanceof net.narutomod.item.ItemRinnegan.SixPathArmor;
            if (sc) {
                STASHED[slot] = s;
                armor.set(slot, ItemStack.f_41583_);
                stashedFrom = armor;
            }
        }
    }

    static void restoreSc() {
        if (stashedFrom != null) {
            for (int slot = 1; slot <= 3; slot++) {
                if (STASHED[slot] != null) {
                    stashedFrom.set(slot, STASHED[slot]);
                    STASHED[slot] = null;
                }
            }
            stashedFrom = null;
        }
    }

    // ---- the forms -----------------------------------------------------------------------------------

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static boolean load() {
        if (tried) {
            return robe != null;
        }
        tried = true;
        try {
            robe = new net.narutomod.client.model.ModelSixPathRobe(net.narutomod.client.model.ModelSixPathRobe.createBodyLayer().m_171564_());
            dojutsu = new net.narutomod.client.model.ModelDojutsu(net.narutomod.client.model.ModelDojutsu.createBodyLayer().m_171564_());
            for (Method m : PlayerModel.class.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) && m.getReturnType() == MeshDefinition.class && m.getParameterCount() == 2) {
                    skinWide = new PlayerModel(LayerDefinition.m_171565_((MeshDefinition) m.invoke(null, new CubeDeformation(0.3F), false), 64, 64).m_171564_(), false);
                    skinSlim = new PlayerModel(LayerDefinition.m_171565_((MeshDefinition) m.invoke(null, new CubeDeformation(0.3F), true), 64, 64).m_171564_(), true);
                }
            }
            for (Field f : PlayerModel.class.getDeclaredFields()) {
                if (f.getType() == boolean.class && !Modifier.isStatic(f.getModifiers())) {
                    f.setAccessible(true);
                    slimField = f;
                }
            }
            LOG.info("Ten Tails forms: models ready (skin overlay {})", skinWide != null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            LOG.error("Ten Tails forms: could not build ShinobiCraft's models", ex);
            robe = null;
        }
        return robe != null;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void copyPose(HumanoidModel from, HumanoidModel to) {
        from.m_102872_(to);
    }

    static void draw(PlayerModel<AbstractClientPlayer> parent, PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                     float age) {
        int s = stageOf(player);
        if (s <= 0 || !load()) {
            return;
        }
        int ov = OverlayTexture.f_118083_;
        // Pale cracked arms and legs (stage 3: black arms, its trousers are ShinobiCraft's).
        boolean slim = false;
        try {
            slim = slimField != null && slimField.getBoolean(parent);
        } catch (IllegalAccessException ignored) {
        }
        PlayerModel<AbstractClientPlayer> sk = slim ? skinSlim : skinWide;
        if (sk != null && s == 3) {
            copyPose(parent, sk);
            VertexConsumer vc = buffers.m_6299_(RenderType.m_110473_(TT_SKIN));
            float c = s == 3 ? 0.1F : 1.0F;
            sk.f_102811_.m_104306_(pose, vc, light, ov, c, c, c, 1.0F);
            sk.f_102812_.m_104306_(pose, vc, light, ov, c, c, c, 1.0F);
            if (s < 3) {
                sk.f_102813_.m_104306_(pose, vc, light, ov, 1.0F, 1.0F, 1.0F, 1.0F);
                sk.f_102814_.m_104306_(pose, vc, light, ov, 1.0F, 1.0F, 1.0F, 1.0F);
            }
        }
        // ShinobiCraft's robe model: stage 1 bare torso + arms + legs, 2 bare torso, 3 the robe.
        copyPose(parent, robe);
        robe.f_102808_.f_104207_ = false;
        robe.f_102809_.f_104207_ = false;
        robe.robe.f_104207_ = s == 3;
        robe.robeRightArm.f_104207_ = s == 3;
        robe.robeLeftArm.f_104207_ = s == 3;
        robe.backSpikes.f_104207_ = false;
        boolean limbs = s != 2;
        robe.f_102811_.f_104207_ = limbs;
        robe.f_102812_.f_104207_ = limbs;
        robe.f_102813_.f_104207_ = limbs;
        robe.f_102814_.f_104207_ = limbs;
        ResourceLocation bodyTex = s == 3 ? SC_ROBE : s == 2 ? TT_BODY2 : TT_BODY;
        VertexConsumer body = buffers.m_6299_(RenderType.m_110473_(bodyTex));
        robe.m_7695_(pose, body, light, ov, 1.0F, 1.0F, 1.0F, 1.0F);
        if (s == 1) {
            // Its bone spikes, bigger (x1.3 about the neck, as in the preview).
            pose.m_85836_();
            robe.f_102810_.m_104299_(pose);
            pose.m_85841_(1.3F, 1.3F, 1.3F);
            pose.m_85837_(0.0D, -0.8D / 16.0D, 0.0D);
            robe.backSpikes.f_104207_ = true;
            robe.backSpikes.m_104306_(pose, body, light, ov, 1.0F, 1.0F, 1.0F, 1.0F);
            robe.backSpikes.f_104207_ = false;
            pose.m_85849_();
        }
        head(parent, pose, buffers, light, s);
        // Body-space extras: skirt, necklace, orbs.
        pose.m_85836_();
        parent.f_102810_.m_104299_(pose);
        pose.m_85841_(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        if (s < 3) {
            skirt(buffers.m_6299_(RenderType.m_110473_(TT_SKIRT)), pose.m_85850_(), light, ov, s == 1 ? new float[]{1.0F, 1.0F, 1.0F}
                    : new float[]{0.45F, 0.45F, 0.45F}, s);
        }
        VertexConsumer white = buffers.m_6299_(RenderType.m_110473_(TT_WHITE));
        // Our drawn Truth-Seeking Orbs were REMOVED (user 2026-11-18): ShinobiCraft's own orbs are the only ones.
        pose.m_85849_();
    }

    private static void head(PlayerModel<AbstractClientPlayer> parent, PoseStack pose, MultiBufferSource buffers, int light, int s) {
        net.narutomod.client.model.ModelDojutsu d = dojutsu;
        copyPose(parent, d);
        d.texture = s == 1 ? TT_HEAD1 : s == 2 ? TT_HEAD2 : SC_HEAD;
        d.headHide = false;
        d.headShine = false;
        d.headwearHide = true;
        d.headwearShine = false;
        d.highlightHide = false;
        d.foreheadHide = s < 3;
        d.onface.f_104207_ = false;
        d.hornMiddle.f_104207_ = false;
        d.crown.f_104207_ = true;
        d.crown.f_233556_ = true;   // its horns, not the band round the head
        ModelPart hornRight = d.crown.m_171324_("hornRight");
        ModelPart hornLeft = d.crown.m_171324_("hornLeft");
        hornRight.f_104207_ = s < 3;
        d.m_7695_(pose, buffers.m_6299_(RenderType.m_110473_(d.texture)), light, OverlayTexture.f_118083_, 1.0F, 1.0F, 1.0F, 1.0F);
        if (s == 3) {
            // Madara: two even horns - the long one again, mirrored.
            pose.m_85836_();
            d.f_102808_.m_104299_(pose);
            d.crown.m_104299_(pose);
            pose.m_85841_(-1.0F, 1.0F, 1.0F);
            hornLeft.m_104306_(pose, buffers.m_6299_(RenderType.m_110473_(SC_HEAD)), light, OverlayTexture.f_118083_, 1.0F, 1.0F, 1.0F, 1.0F);
            pose.m_85849_();
        }
    }

    /**
     * The skirt (Obito v2, preview tools/preview/obito_v2_preview.py): 14 ragged panels round the waist (body pixels, y
     * down), alternating inner / outer so they overlap, each tilted out 14-22 degrees; tt_skirt.png carries the folds
     * and the torn hem (cut out by alpha). Stage 1 dark purple as painted, stage 2 darkened to near black.
     */
    private static void skirt(VertexConsumer vc, PoseStack.Pose e, int light, int ov, float[] c, int seed) {
        int n = 14;
        float top = 10.5F;
        Random rnd = new Random(seed * 31L + 7L);
        for (int k = 0; k < n; k++) {
            double a = Math.PI * 2.0D * k / n + (rnd.nextFloat() - 0.5F) * 0.16F;
            float ring = k % 2 == 1 ? 1.0F : 1.12F;
            float cx = (float) (4.4D * ring * Math.cos(a)), cz = (float) (2.6D * ring * Math.sin(a));
            float nx = (float) (Math.cos(a) / 4.4D), nz = (float) (Math.sin(a) / 2.6D);
            float nn = (float) Math.sqrt(nx * nx + nz * nz);
            nx /= nn;
            nz /= nn;
            float tx = -nz, tz = nx;
            float w0 = 1.9F, w1 = 2.7F + rnd.nextFloat() * 0.6F;
            float len = 14.0F + (rnd.nextFloat() - 0.5F) * 2.0F;
            double tilt = Math.toRadians(14.0D + rnd.nextFloat() * 8.0D);
            float bx = cx + nx * len * (float) Math.sin(tilt), by = top + len * (float) Math.cos(tilt), bz = cz + nz * len * (float) Math.sin(tilt);
            float u0 = rnd.nextFloat() * 0.7F, u1 = u0 + 0.3F;
            float ny = -(float) Math.sin(tilt);
            vtx(vc, e, cx - tx * w0, top, cz - tz * w0, c, u0, 0.0F, ov, light, nx, ny, nz);
            vtx(vc, e, cx + tx * w0, top, cz + tz * w0, c, u1, 0.0F, ov, light, nx, ny, nz);
            vtx(vc, e, bx + tx * w1, by, bz + tz * w1, c, u1, 1.0F, ov, light, nx, ny, nz);
            vtx(vc, e, bx - tx * w1, by, bz - tz * w1, c, u0, 1.0F, ov, light, nx, ny, nz);
        }
    }

    private static void cube(VertexConsumer vc, PoseStack.Pose e, float x, float y, float z, float r, float grey, int light, int ov) {
        float[] c = {grey, grey, grey};
        float[][] n = {{0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}};
        for (float[] f : n) {
            Vector3f a = new Vector3f(f[0], f[1], f[2]);
            Vector3f u = Math.abs(f[1]) > 0.5F ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
            Vector3f v = new Vector3f(a).cross(u);
            Vector3f o = new Vector3f(x, y, z).add(new Vector3f(a).mul(r));
            Vector3f[] q = {new Vector3f(o).sub(new Vector3f(u).mul(r)).sub(new Vector3f(v).mul(r)), new Vector3f(o).add(new Vector3f(u).mul(r)).sub(new Vector3f(v).mul(r)),
                    new Vector3f(o).add(new Vector3f(u).mul(r)).add(new Vector3f(v).mul(r)), new Vector3f(o).sub(new Vector3f(u).mul(r)).add(new Vector3f(v).mul(r))};
            for (Vector3f p : q) {
                vtx(vc, e, p.x, p.y, p.z, c, 0.5F, 0.5F, ov, light, f[0], f[1], f[2]);
            }
        }
    }

    /** A lit sphere (normals out, so the game shades it) - a Truth-Seeking Orb. */
    private static void sphere(VertexConsumer vc, PoseStack.Pose e, float x, float y, float z, float r, float grey, int light, int ov) {
        float[] c = {grey, grey, grey * 1.1F};
        int stacks = 8, slices = 12;
        for (int i = 0; i < stacks; i++) {
            for (int j = 0; j < slices; j++) {
                int[][] corners = {{i, j}, {i + 1, j}, {i + 1, j + 1}, {i, j + 1}};
                for (int[] k : corners) {
                    double th = Math.PI * k[0] / stacks, ph = Math.PI * 2.0D * k[1] / slices;
                    float nx = (float) (Math.sin(th) * Math.cos(ph)), ny = (float) Math.cos(th), nz = (float) (Math.sin(th) * Math.sin(ph));
                    vtx(vc, e, x + nx * r, y + ny * r, z + nz * r, c, 0.5F, 0.5F, ov, light, nx, ny, nz);
                }
            }
        }
    }

    private static void vtx(VertexConsumer vc, PoseStack.Pose e, float x, float y, float z, float[] c, float u, float v, int ov, int light,
                            float nx, float ny, float nz) {
        Vector4f p = e.m_252922_().transform(new Vector4f(x, y, z, 1.0F));
        Vector3f n = e.m_252943_().transform(new Vector3f(nx, ny, nz));
        vc.m_5954_(p.x(), p.y(), p.z(), c[0], c[1], c[2], 1.0F, u, v, ov, light, n.x(), n.y(), n.z());
    }

    // ---- the stage 2 -> 3 pillar ---------------------------------------------------------------------

    private static final class Pillar {
        final int id;
        final Vec3 at;
        long start;

        Pillar(int id, Vec3 at, long start) {
            this.id = id;
            this.at = at;
            this.start = start;
        }
    }

    private static final List<Pillar> PILLARS = new ArrayList<>();

    static void pillar(int id, double x, double y, double z, int phase) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            return;
        }
        long now = mc.f_91073_.m_46467_();
        if (phase == 2) {
            ORBS.removeIf(o -> o.id == id);
            ORBS.add(new Pillar(id, new Vec3(x, y, z), now));
            return;
        }
        for (Pillar p : PILLARS) {
            if (p.id == id) {
                if (phase == 1) {
                    p.start = now - TenTailsForms.CHARGE;   // line the eruption up with the server's
                }
                return;
            }
        }
        PILLARS.add(new Pillar(id, new Vec3(x, y, z), phase == 1 ? now - TenTailsForms.CHARGE : now));
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || PILLARS.isEmpty() && ORBS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            PILLARS.clear();
            ORBS.clear();
            return;
        }
        long now = mc.f_91073_.m_46467_();
        Vec3 cam = event.getCamera().m_90583_();
        Matrix4f m = event.getPoseStack().m_85850_().m_252922_();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        for (Iterator<Pillar> it = PILLARS.iterator(); it.hasNext(); ) {
            Pillar p = it.next();
            float t = EffectTime.age(p.start, now, event.getPartialTick());
            if (t > TenTailsForms.END + 2 || t < -40.0F) {
                it.remove();
                continue;
            }
            boolean mine = mc.f_91074_ != null && mc.f_91074_.m_19879_() == p.id;
            drawPillar(buffers, m, new Vector3f((float) (p.at.f_82479_ - cam.f_82479_), (float) (p.at.f_82480_ - cam.f_82480_),
                    (float) (p.at.f_82481_ - cam.f_82481_)), t, mine);
        }
        for (Iterator<Pillar> it = ORBS.iterator(); it.hasNext(); ) {
            Pillar o = it.next();
            float t = EffectTime.age(o.start, now, event.getPartialTick());
            if (t > TenTailsForms.ORB_END + 12 || t < -40.0F) {
                it.remove();
                continue;
            }
            drawOrb(buffers, m, new Vector3f((float) (o.at.f_82479_ - cam.f_82479_), (float) (o.at.f_82480_ - cam.f_82480_),
                    (float) (o.at.f_82481_ - cam.f_82481_)), t);
        }
        buffers.m_109912_(RenderType.m_269166_());
        buffers.m_109912_(RenderType.m_110502_());
    }

    // ---- the transformation orb (user clip; preview tools/preview/tt_orb_preview.py, "perfection") ----

    private static final List<Pillar> ORBS = new ArrayList<>();
    private static final float ORB_R = 1.6F, ORB_UP = 1.0F;
    private static List<Vector3f[]> orbFaces;
    private static final Vector3f LIGHT = new Vector3f(0.4F, 0.8F, -0.4F).normalize();

    /** An icosahedron split once: 80 flat faces, the low-poly look of the clip. */
    private static List<Vector3f[]> faces() {
        if (orbFaces != null) {
            return orbFaces;
        }
        float g = (1.0F + (float) Math.sqrt(5.0D)) / 2.0F;
        float[][] v0 = {{-1, g, 0}, {1, g, 0}, {-1, -g, 0}, {1, -g, 0}, {0, -1, g}, {0, 1, g}, {0, -1, -g}, {0, 1, -g}, {g, 0, -1}, {g, 0, 1},
                {-g, 0, -1}, {-g, 0, 1}};
        int[][] f0 = {{0, 11, 5}, {0, 5, 1}, {0, 1, 7}, {0, 7, 10}, {0, 10, 11}, {1, 5, 9}, {5, 11, 4}, {11, 10, 2}, {10, 7, 6}, {7, 1, 8},
                {3, 9, 4}, {3, 4, 2}, {3, 2, 6}, {3, 6, 8}, {3, 8, 9}, {4, 9, 5}, {2, 4, 11}, {6, 2, 10}, {8, 6, 7}, {9, 8, 1}};
        List<Vector3f[]> out = new ArrayList<>();
        for (int[] f : f0) {
            Vector3f a = new Vector3f(v0[f[0]][0], v0[f[0]][1], v0[f[0]][2]).normalize();
            Vector3f b = new Vector3f(v0[f[1]][0], v0[f[1]][1], v0[f[1]][2]).normalize();
            Vector3f c = new Vector3f(v0[f[2]][0], v0[f[2]][1], v0[f[2]][2]).normalize();
            Vector3f ab = new Vector3f(a).add(b).normalize(), bc = new Vector3f(b).add(c).normalize(), ca = new Vector3f(c).add(a).normalize();
            out.add(new Vector3f[]{a, ab, ca});
            out.add(new Vector3f[]{b, bc, ab});
            out.add(new Vector3f[]{c, ca, bc});
            out.add(new Vector3f[]{ab, bc, ca});
        }
        orbFaces = out;
        return out;
    }

    private static void drawOrb(MultiBufferSource buffers, Matrix4f m, Vector3f feet, float t) {
        int seal = TenTailsForms.ORB_SEAL, shatter = TenTailsForms.ORB_SHATTER, end = TenTailsForms.ORB_END;
        Vector3f c = new Vector3f(feet).add(0.0F, ORB_UP, 0.0F);
        VertexConsumer dark = buffers.m_6299_(RenderType.m_269166_());
        if (t < seal) {
            float k = t / seal;
            // Black tendrils bursting up round you and curling in.
            Random tr = new Random(41L);
            for (int i = 0; i < 12; i++) {
                double a0 = tr.nextDouble() * Math.PI * 2.0D;
                float r0 = 0.8F + tr.nextFloat() * 1.4F, h = 1.5F + tr.nextFloat() * 2.0F, ph = tr.nextFloat() * 6.0F;
                Vector3f prev = null;
                for (int j = 0; j <= 8; j++) {
                    float sj = j / 8.0F;
                    float rr = r0 * (1.0F - 0.6F * sj * k);
                    double a = a0 + 0.8D * sj + Math.sin(t * 0.6F + ph + sj * 4.0F) * 0.25D;
                    Vector3f p = new Vector3f(feet).add((float) Math.cos(a) * rr, h * sj * Math.min(1.0F, k * 1.6F), (float) Math.sin(a) * rr);
                    if (prev != null) {
                        ribbon(dark, m, prev, p, 0.11F * (1.0F - 0.45F * k) * (1.0F - 0.5F * sj), 0.03F, 0.02F, 0.05F, 1.0F);
                    }
                    prev = p;
                }
            }
            // Light-purple triangles flying in onto the shell.
            Random sr = new Random(77L);
            for (int i = 0; i < 26; i++) {
                double a0 = sr.nextDouble() * Math.PI * 2.0D;
                float r0 = 3.0F + sr.nextFloat() * 3.0F, y0 = sr.nextFloat() * 3.0F, sz = 0.3F + sr.nextFloat() * 0.4F;
                float rr = r0 * (1.0F - k) + ORB_R * k;
                double a = a0 + k * 2.0F;
                Vector3f p = new Vector3f(feet).add((float) Math.cos(a) * rr, y0 * (1.0F - k) + (ORB_UP + (y0 / 3.0F - 0.5F) * ORB_R) * k,
                        (float) Math.sin(a) * rr);
                Vector3f[] q = new Vector3f[3];
                for (int j = 0; j < 3; j++) {
                    double aj = a0 + j * 2.1D;
                    q[j] = new Vector3f(p).add((float) Math.cos(aj) * sz * 0.5F, (float) Math.sin(j * 2.1D + t) * sz * 0.5F, (float) Math.sin(aj) * sz * 0.5F);
                }
                quad(dark, m, q[0], q[1], q[2], q[2], 0.78F, 0.63F, 1.0F, 0.9F);
            }
            return;
        }
        if (t >= end) {
            return;
        }
        List<Vector3f[]> fs = faces();
        for (int i = 0; i < fs.size(); i++) {
            Random fr = new Random(i * 7919L + 3L);
            boolean hole = i % 6 == 0;
            float delay = hole ? fr.nextFloat() * 1.5F : 3.0F + fr.nextFloat() * 10.0F;
            float out = 0.02F + fr.nextFloat() * 0.05F, up = -0.01F + fr.nextFloat() * 0.05F;
            Vector3f spin = new Vector3f(fr.nextFloat() - 0.5F, fr.nextFloat() - 0.5F, fr.nextFloat() - 0.5F);
            Vector3f[] tri = fs.get(i);
            Vector3f[] p = new Vector3f[3];
            float snap = t < seal + 3 ? 1.25F - 0.25F * (t - seal) / 3.0F : 1.0F;
            for (int j = 0; j < 3; j++) {
                p[j] = new Vector3f(tri[j]).mul(ORB_R * snap).add(c);
            }
            float age = t - shatter - delay;
            if (age > 0.0F) {
                if (hole && age > 1.5F) {
                    continue;
                }
                float scale = Math.max(0.0F, 1.0F - age / 26.0F);
                if (scale <= 0.0F) {
                    continue;
                }
                Vector3f cen = new Vector3f(p[0]).add(p[1]).add(p[2]).div(3.0F);
                Vector3f n = new Vector3f(cen).sub(c).normalize();
                Vector3f move = new Vector3f(n).mul(out * age).add(0.0F, up * age - 0.009F * age * age, 0.0F);
                org.joml.Quaternionf q = new org.joml.Quaternionf().rotateAxis(age * 0.25F, spin.lengthSquared() > 1.0E-6F ? new Vector3f(spin).normalize()
                        : new Vector3f(0, 1, 0));
                for (int j = 0; j < 3; j++) {
                    Vector3f d = new Vector3f(p[j]).sub(cen).mul(scale);
                    q.transform(d);
                    p[j] = d.add(cen).add(move);
                }
            }
            Vector3f n = new Vector3f(p[1]).sub(p[0]).cross(new Vector3f(p[2]).sub(p[0]));
            float shade = n.lengthSquared() > 1.0E-9F ? 0.82F + 0.18F * Math.abs(n.normalize().dot(LIGHT)) : 0.9F;
            quad(dark, m, p[0], p[1], p[2], p[2], shade, shade, shade * 1.01F, 1.0F);
        }
    }

    /** A flat strip from a to b, w either side, turned to face the camera (at the origin); drawn both ways round. */
    private static void ribbon(VertexConsumer out, Matrix4f m, Vector3f a, Vector3f b, float w, float red, float green, float blue, float alpha) {
        Vector3f along = new Vector3f(b).sub(a);
        Vector3f side = new Vector3f(along).cross(new Vector3f(a).negate());
        if (side.lengthSquared() < 1.0E-10F) {
            return;
        }
        side.normalize().mul(w);
        quad(out, m, new Vector3f(a).sub(side), new Vector3f(b).sub(side), new Vector3f(b).add(side), new Vector3f(a).add(side), red, green, blue, alpha);
    }

    /** The screen tint while an orb near you forms (purple), and the short dim after it shatters. */
    private static void onGui(net.minecraftforge.client.event.RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.m_91087_();
        if (ORBS.isEmpty() || mc.f_91073_ == null || mc.f_91074_ == null) {
            return;
        }
        long now = mc.f_91073_.m_46467_();
        float purple = 0.0F, dim = 0.0F;
        for (Pillar o : ORBS) {
            if (o.id != mc.f_91074_.m_19879_() && mc.f_91074_.m_20182_().m_82554_(o.at) > 12.0D) {
                continue;
            }
            float t = EffectTime.age(o.start, now, event.getPartialTick());
            if (t < TenTailsForms.ORB_SEAL) {
                purple = Math.max(purple, 0.5F * Math.min(1.0F, t / 2.0F));
            } else if (t >= TenTailsForms.ORB_END && t < TenTailsForms.ORB_END + 10) {
                dim = Math.max(dim, 0.35F * (1.0F - (t - TenTailsForms.ORB_END) / 10.0F));
            }
        }
        int w = mc.m_91268_().m_85445_(), h = mc.m_91268_().m_85446_();
        if (purple > 0.0F) {
            event.getGuiGraphics().m_280509_(0, 0, w, h, ((int) (purple * 255) << 24) | 0x6E28AA);
        }
        if (dim > 0.0F) {
            event.getGuiGraphics().m_280509_(0, 0, w, h, (int) (dim * 255) << 24);
        }
    }

    private static void drawPillar(MultiBufferSource buffers, Matrix4f m, Vector3f g, float t, boolean mine) {
        int charge = TenTailsForms.CHARGE, holdEnd = TenTailsForms.HOLD_END;
        VertexConsumer dark = buffers.m_6299_(RenderType.m_269166_());
        VertexConsumer glow = buffers.m_6299_(RenderType.m_110502_());
        Vector3f eye = new Vector3f(0.0F, 0.0F, 0.0F);
        if (t < charge) {
            // Charge: black lightning crawling over the ground towards you, more each tick.
            Random rnd = new Random((long) (t / 2.0F) * 977L);
            List<Vector3f[]> lines = new ArrayList<>();
            for (int i = 0; i < 3 + (int) t; i++) {
                double a = rnd.nextDouble() * Math.PI * 2.0D;
                float r = 1.5F + rnd.nextFloat() * (2.0F + t * 0.5F);
                Vector3f from = new Vector3f(g).add((float) Math.cos(a) * r, 0.1F, (float) Math.sin(a) * r);
                ChidoriLook.jagged(from, new Vector3f(g).add(0.0F, 0.6F + rnd.nextFloat() * 2.0F, 0.0F), rnd, lines, true);
            }
            ChidoriLook.stroke(buffers, m, lines, eye, true, 1.0F, 6.0F);
            return;
        }
        float grow = Math.min(1.0F, (t - charge) / 2.0F);
        float fade = t < holdEnd ? 1.0F : Math.max(0.0F, 1.0F - (t - holdEnd) / 18.0F);
        float see = mine ? 0.28F : 1.0F;   // your own: see-through, or it fills your screen
        float top = 160.0F * grow;
        float bottom = t < holdEnd ? 0.0F : 160.0F * (1.0F - fade);
        float R = 4.5F * (0.5F + 0.5F * grow) * (0.6F + 0.4F * fade);
        float flick = 1.0F + 0.08F * (float) Math.sin(t * 2.3F);
        float a = fade * see;
        for (int k = 0; k < 12; k++) {          // soft dark halo
            float f = 1.0F - k / 12.0F;
            cylinder(dark, m, g, R * (1.2F + 0.9F * f) * flick, bottom, top, 0.024F, 0.012F, 0.04F, 0.16F * a);
        }
        cylinder(dark, m, g, R * 1.12F, bottom, top, 0.0F, 0.0F, 0.0F, 0.9F * a);              // black rim
        cylinder(glow, m, g, R * 1.0F, bottom, top, 0.47F, 0.41F, 0.59F, 0.9F * a);           // lilac edge
        cylinder(glow, m, g, R * 0.85F, bottom, top, 0.88F, 0.87F, 0.94F, 1.0F * a);          // white
        cylinder(glow, m, g, R * 0.5F, bottom, top, 1.0F, 1.0F, 1.0F, 1.0F * a);              // white core
        // Black lightning running up inside, re-cut every 2 ticks.
        Random rnd = new Random((long) (t / 2.0F) * 7919L + 13L);
        List<Vector3f[]> lines = new ArrayList<>();
        for (int i = 0; i < 14; i++) {
            float y0 = bottom + rnd.nextFloat() * Math.max(1.0F, top * 0.6F - bottom);
            Vector3f from = new Vector3f(g).add((rnd.nextFloat() - 0.5F) * R * 1.6F, y0, (rnd.nextFloat() - 0.5F) * R * 1.6F);
            Vector3f to = new Vector3f(from).add((rnd.nextFloat() - 0.5F) * R, 12.0F + rnd.nextFloat() * 14.0F, (rnd.nextFloat() - 0.5F) * R);
            ChidoriLook.jagged(from, to, rnd, lines, true);
        }
        ChidoriLook.stroke(buffers, m, lines, eye, true, Math.min(1.0F, fade * 2.5F) * (mine ? 0.6F : 1.0F), 18.0F);
        // Black flames licking up round the base.
        Random fr = new Random((long) t * 31L);
        for (int i = 0; i < 26; i++) {
            double an = fr.nextDouble() * Math.PI * 2.0D;
            float r = R * (0.8F + fr.nextFloat() * 1.8F), h = 2.0F + fr.nextFloat() * 4.0F, w = 0.5F + fr.nextFloat() * 0.6F;
            float cx = (float) Math.cos(an), cz = (float) Math.sin(an);
            Vector3f b0 = new Vector3f(g).add(cx * r - cz * w, 0.0F, cz * r + cx * w);
            Vector3f b1 = new Vector3f(g).add(cx * r + cz * w, 0.0F, cz * r - cx * w);
            Vector3f tip = new Vector3f(g).add(cx * r * 0.8F, h, cz * r * 0.8F);
            quad(dark, m, b0, b1, tip, tip, 0.03F, 0.015F, 0.05F, 0.8F * fade * fade * see);
        }
        // Dust ring rolling out over the ground.
        float age = t - charge;
        float ring = Math.min(45.0F, 4.0F + age * 2.2F), ra = Math.max(0.0F, 0.66F - age * 0.012F);
        if (ra > 0.0F) {
            annulus(dark, m, new Vector3f(g).add(0.0F, 0.6F, 0.0F), ring - 3.0F, ring, 0.55F, 0.49F, 0.42F, ra);
        }
    }

    private static void cylinder(VertexConsumer out, Matrix4f m, Vector3f c, float r, float y0, float y1, float red, float green, float blue,
                                 float alpha) {
        if (alpha <= 0.0F || y1 <= y0) {
            return;
        }
        int seg = 24;
        for (int i = 0; i < seg; i++) {
            double a0 = Math.PI * 2.0D * i / seg, a1 = Math.PI * 2.0D * (i + 1) / seg;
            Vector3f p0 = new Vector3f(c).add((float) Math.cos(a0) * r, y0, (float) Math.sin(a0) * r);
            Vector3f p1 = new Vector3f(c).add((float) Math.cos(a1) * r, y0, (float) Math.sin(a1) * r);
            Vector3f q1 = new Vector3f(p1).add(0.0F, y1 - y0, 0.0F), q0 = new Vector3f(p0).add(0.0F, y1 - y0, 0.0F);
            quad(out, m, p0, p1, q1, q0, red, green, blue, alpha);
        }
    }

    private static void annulus(VertexConsumer out, Matrix4f m, Vector3f c, float inner, float outer, float red, float green, float blue, float alpha) {
        int seg = 48;
        for (int i = 0; i < seg; i++) {
            double a0 = Math.PI * 2.0D * i / seg, a1 = Math.PI * 2.0D * (i + 1) / seg;
            Vector3f i0 = new Vector3f(c).add((float) Math.cos(a0) * inner, 0.0F, (float) Math.sin(a0) * inner);
            Vector3f i1 = new Vector3f(c).add((float) Math.cos(a1) * inner, 0.0F, (float) Math.sin(a1) * inner);
            Vector3f o1 = new Vector3f(c).add((float) Math.cos(a1) * outer, 0.0F, (float) Math.sin(a1) * outer);
            Vector3f o0 = new Vector3f(c).add((float) Math.cos(a0) * outer, 0.0F, (float) Math.sin(a0) * outer);
            quad(out, m, i0, i1, o1, o0, red, green, blue, alpha);
        }
    }

    /** A quad drawn both ways round. */
    private static void quad(VertexConsumer out, Matrix4f m, Vector3f a, Vector3f b, Vector3f c, Vector3f d, float red, float green, float blue,
                             float alpha) {
        Vector3f[] q = {a, b, c, d};
        for (int i = 0; i < 4; i++) {
            out.m_252986_(m, q[i].x, q[i].y, q[i].z).m_85950_(red, green, blue, alpha).m_5752_();
        }
        for (int i = 3; i >= 0; i--) {
            out.m_252986_(m, q[i].x, q[i].y, q[i].z).m_85950_(red, green, blue, alpha).m_5752_();
        }
    }
}
