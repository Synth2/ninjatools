package net.homer.ninjatools;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/** Electric uppercut: fist crackle, rising sweep, contact spokes, short launch trail.
 * Uses the existing Chidori bolt renderer. No world entities or particle clouds.
 * Its timing follows ult_uppercut at rate 1.3, with the original three-tick launch freeze.
 */
final class ThunderFistClient {
    private static final Logger LOG = LogManager.getLogger("ninjatools/rising-fist-client");
    private static final int LIFE = 12;
    private static final List<Show> SHOWS = new ArrayList<>();
    // Hand centres from tools/anims.py uppercut keys: seconds, right, up, forward (blocks).
    // Linear hand interpolation approximates the existing Catmull-Rom pose animation.
    private static final double[][] HAND = {
        {0, .52549, .75854, -.26748}, {.06, .52549, .75854, -.26748},
        {.14, .39432, 1.93946, .15366}, {.22, .42711, 2.06316, -.03752},
        {.38, .42711, 2.06316, -.03752}, {.5, .31890, 1.87624, .26552}
    };
    private static final class Show {
        final ClientLevel level;
        final int caster, target;
        final long start;
        final boolean blocked;
        boolean drawn;
        Show(ClientLevel level, int caster, int target, boolean blocked) {
            this.level=level; this.caster=caster; this.target=target; this.blocked=blocked;
            start=level.m_46467_();
        }
    }
    private ThunderFistClient() {}
    static void init() {
        MinecraftForge.EVENT_BUS.addListener(ThunderFistClient::render);
        MinecraftForge.EVENT_BUS.addListener(ThunderFistClient::tick);
    }
    static void start(int caster, int target, boolean blocked) {
        ClientLevel level=Minecraft.m_91087_().f_91073_;
        if (level==null) return;
        SHOWS.removeIf(s -> s.level!=level || s.caster==caster);
        if (SHOWS.size()>=64) SHOWS.remove(0);
        SHOWS.add(new Show(level,caster,target,blocked));
        LOG.info("received electric sweep: caster={}, target={}, blocked={}",caster,target,blocked);
    }
    private static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END) return;
        ClientLevel level=Minecraft.m_91087_().f_91073_;
        SHOWS.removeIf(s -> level!=s.level || level.m_46467_()-s.start>LIFE);
    }
    private static void render(RenderLevelStageEvent event) {
        if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES || SHOWS.isEmpty()) return;
        Minecraft mc=Minecraft.m_91087_();
        ClientLevel level=mc.f_91073_;
        if (level==null) { SHOWS.clear(); return; }
        Vec3 camera=event.getCamera().m_90583_();
        MultiBufferSource.BufferSource buffers=mc.m_91269_().m_110104_();
        Matrix4f matrix=event.getPoseStack().m_85850_().m_252922_();
        try {
            for (Iterator<Show> it=SHOWS.iterator();it.hasNext();) {
                Show s=it.next();
                float age=(float)(level.m_46467_()-s.start)+event.getPartialTick();
                if (level!=s.level || age>LIFE || age<0) { it.remove(); continue; }
                Entity caster=level.m_6815_(s.caster), target=level.m_6815_(s.target);
                if (caster==null || target==null || caster.m_213877_() || target.m_213877_()) continue;
                draw(s,caster,target,age,event.getPartialTick(),camera,matrix,buffers);
                if (!s.drawn) {
                    LOG.info("rendered electric sweep: caster={}, target={}, age={}",s.caster,s.target,age);
                    s.drawn=true;
                }
            }
        } finally { buffers.m_109912_(RenderType.m_110502_()); }
    }
    private static Vector3f v(Vec3 p) {
        return new Vector3f((float)p.f_82479_,(float)p.f_82480_,(float)p.f_82481_);
    }
    private static Vec3 point(Vec3 feet,Vec3 forward,Vec3 right,double x,double y,double z) {
        return feet.m_82549_(right.m_82490_(x)).m_82549_(forward.m_82490_(z)).m_82520_(0,y,0);
    }
    private static Vec3 hand(Vec3 feet,Vec3 forward,Vec3 right,float age) {
        double time=Math.min(.5,age*1.3/20.0);
        for (int i=1;i<HAND.length;i++) {
            double[] a=HAND[i-1], b=HAND[i];
            if (time<=b[0]) {
                double t=(time-a[0])/(b[0]-a[0]);
                return point(feet,forward,right,a[1]+(b[1]-a[1])*t,a[2]+(b[2]-a[2])*t,a[3]+(b[3]-a[3])*t);
            }
        }
        return point(feet,forward,right,HAND[5][1],HAND[5][2],HAND[5][3]);
    }
    private static void bolt(List<Vector3f[]> lines,Vec3 a,Vec3 b,Random r,boolean branch) {
        ChidoriLook.jagged(v(a),v(b),r,lines,branch);
    }
    private static double jitter(Random r,double range) { return (r.nextDouble()*2-1)*range; }
    private static void draw(Show s,Entity caster,Entity target,float age,float partial,
                             Vec3 camera,Matrix4f matrix,MultiBufferSource buffers) {
        Vec3 feet=caster.m_20318_(partial).m_82546_(camera);
        Vec3 body=target.m_20318_(partial).m_82546_(camera).m_82520_(0,target.m_20206_()*.6,0);
        double yaw=Math.toRadians(caster.m_146908_());
        Vec3 forward=new Vec3(-Math.sin(yaw),0,Math.cos(yaw));
        Vec3 right=new Vec3(-forward.f_82481_,0,forward.f_82479_);
        Random r=new Random(s.caster*7919L+s.start*31+(int)(age*1.5));
        Vector3f eye=new Vector3f();
        List<Vector3f[]> lines=new ArrayList<>();
        Vec3 fist=hand(feet,forward,right,age);
        if (age<6) {
            for (int i=0;i<5;i++) {
                Vec3 offset=new Vec3(jitter(r,.24),jitter(r,.25),jitter(r,.24));
                bolt(lines,fist.m_82549_(offset),fist.m_82546_(offset),r,false);
            }
            ChidoriLook.stroke(buffers,matrix,lines,eye,false,Math.min(1,(6-age)/2),.55F);
            lines.clear();
        }
        // Revealed from hip to overhead, then dissolved. Three fine strands, not a ground column.
        if (age>=.8F && age<6) {
            double tip=Math.min(1,(age-.8)/2.2), tail=Math.max(0,(age-3)/3);
            for (int strand=0;strand<3;strand++) {
                Vec3 prev=null;
                for (int k=0;k<=18;k++) {
                    double t=tail+(tip-tail)*k/18;
                    Vec3 p=point(feet,forward,right,.4+strand*.065,.65+1.48*t,-.22+.65*Math.sin(Math.PI*t));
                    if (prev!=null) lines.add(new Vector3f[]{v(prev),v(p)});
                    prev=p;
                }
                ChidoriLook.stroke(buffers,matrix,lines,eye,false,Math.min(1,(6-age)/2)*(1-strand*.24F),strand==0?.85F:.4F);
                lines.clear();
            }
        }
        if (age>=1.5F && age<4.5F) {
            Vec3 hit=body.m_82546_(forward.m_82490_(target.m_20205_()*.5+.05));
            bolt(lines,fist,hit,r,false);
            for (int i=0;i<8;i++) {
                double angle=i*Math.PI/4;
                Vec3 end=hit.m_82549_(right.m_82490_(Math.cos(angle)*(.55+r.nextDouble()*.4)))
                        .m_82549_(forward.m_82490_(Math.sin(angle)*.5)).m_82520_(0,.3+r.nextDouble()*.95,0);
                bolt(lines,hit,end,r,i%3==0);
            }
            ChidoriLook.stroke(buffers,matrix,lines,eye,false,Math.min(1,4.5F-age),.6F);
            lines.clear();
        }
        if (!s.blocked && age>=4) {
            for (int i=0;i<4;i++) {
                Vec3 a=body.m_82520_(jitter(r,.35),jitter(r,.6),jitter(r,.3));
                bolt(lines,a,a.m_82520_(jitter(r,.35),-.45,jitter(r,.3)),r,false);
            }
            if (age<9) {
                for (int i=0;i<3;i++) {
                    Vec3 a=body.m_82549_(right.m_82490_((i-1)*.25)).m_82520_(0,-.35,0);
                    bolt(lines,a,a.m_82520_(0,-.9,0).m_82546_(forward.m_82490_(.1)),r,false);
                }
            }
            ChidoriLook.stroke(buffers,matrix,lines,eye,false,Math.min(.8F,(LIFE-age)/4),.42F);
        }
    }
}
