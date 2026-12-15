package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Matrix4f;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Whole-body rotation around the existing model origin; never rotates the player's camera or hitbox.
 * Pale, tapered wind ribbons follow the kick. A separate translucent pass preserves depth and readability.
 */
final class LeafKickClient {
    private static final Logger LOG=LogManager.getLogger("ninjatools/leaf-kicks-client");
    private static final Map<Integer,Show> SHOWS=new HashMap<>();
    private static final Set<Integer> PUSHED=new HashSet<>();
    private static final class Show {
        final ClientLevel level;
        final int kind, length;
        final long start;
        boolean drawn;
        Show(ClientLevel level,int kind,int length) {
            this.level=level;this.kind=kind;this.length=length;start=level.m_46467_();
        }
    }
    private LeafKickClient() {}
    static void init() {
        MinecraftForge.EVENT_BUS.addListener(LeafKickClient::tick);
        MinecraftForge.EVENT_BUS.addListener(LeafKickClient::render);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,false,RenderLivingEvent.Pre.class,LeafKickClient::pre);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST,true,RenderLivingEvent.Post.class,LeafKickClient::post);
    }
    static boolean busy(Entity e) {
        Show s=SHOWS.get(e.m_19879_());
        return s!=null && e.m_9236_()==s.level && s.level.m_46467_()-s.start<s.length;
    }
    static void update(int id,int kind,int ticks) {
        Minecraft mc=Minecraft.m_91087_();
        if(kind==LeafKicks.STOP) SHOWS.remove(id);
        else if(mc.f_91073_!=null && (kind==LeafKicks.TORNADO || kind==LeafKicks.HURRICANE || kind==LeafKicks.RISE)) {
            if(SHOWS.size()>=128) SHOWS.clear();
            SHOWS.put(id,new Show(mc.f_91073_,kind,Math.min(30,ticks)));
        }
        if(mc.f_91074_!=null && mc.f_91074_.m_19879_()==id) NinjaToolsClient.leafKickMotion(kind,ticks);
        LOG.info("received caster={} kind={} ticks={}",id,kind,ticks);
    }
    private static float age(Show s,float partial) { return (float)(s.level.m_46467_()-s.start)+partial; }
    private static void tick(TickEvent.ClientTickEvent event) {
        if(event.phase!=TickEvent.Phase.END) return;
        Minecraft mc=Minecraft.m_91087_();
        SHOWS.entrySet().removeIf(e -> {
            Show s=e.getValue(); boolean expired=s.level!=mc.f_91073_ || age(s,0)>=s.length;
            if(expired && mc.f_91074_!=null && mc.f_91074_.m_19879_()==e.getKey()) NinjaToolsClient.leafKickMotion(-1,0);
            return expired;
        });
        if(mc.f_91073_==null) { PUSHED.clear(); NinjaToolsClient.leafKickMotion(-1,0); }
    }
    private static void pre(RenderLivingEvent.Pre<?,?> event) {
        Entity entity=event.getEntity(); Show s=SHOWS.get(entity.m_19879_());
        if(s==null || s.level!=entity.m_9236_()) return;
        float age=age(s,event.getPartialTick());
        if(age<0 || age>=s.length) return;
        event.getPoseStack().m_85836_();
        event.getPoseStack().m_252781_(Axis.f_252436_.m_252977_(-LeafKicks.turn(s.kind,age)));
        PUSHED.add(entity.m_19879_());
    }
    private static void post(RenderLivingEvent.Post<?,?> event) {
        if(PUSHED.remove(event.getEntity().m_19879_())) event.getPoseStack().m_85849_();
    }
    private static void render(RenderLevelStageEvent event) {
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || SHOWS.isEmpty()) return;
        Minecraft mc=Minecraft.m_91087_(); if(mc.f_91073_==null) return;
        Vec3 camera=event.getCamera().m_90583_();
        MultiBufferSource.BufferSource buffers=mc.m_91269_().m_110104_();
        VertexConsumer out=buffers.m_6299_(RenderType.m_269166_());
        PoseStack stack=event.getPoseStack();
        try {
            for(Map.Entry<Integer,Show> entry:SHOWS.entrySet()) {
                Show s=entry.getValue(); float age=age(s,event.getPartialTick());
                if(s.level!=mc.f_91073_ || age<0 || age>=s.length) continue;
                Entity entity=mc.f_91073_.m_6815_(entry.getKey());
                if(entity==null || entity.m_213877_()) continue;
                Vec3 at=entity.m_20318_(event.getPartialTick()).m_82546_(camera);
                stack.m_85836_();
                try {
                    stack.m_85837_(at.f_82479_,at.f_82480_,at.f_82481_);
                    // Match the rendered model's yaw and full-body spin; local +z faces forward.
                    stack.m_252781_(Axis.f_252436_.m_252977_(-entity.m_146908_()));
                    Matrix4f matrix=stack.m_85850_().m_252922_();
                    double turn=-Math.toRadians(LeafKicks.turn(s.kind,age));
                    float fade=Math.min(1,age/1.5F)*Math.min(1,(s.length-age)/3);
                    if(s.kind==LeafKicks.TORNADO) {
                        for(int j=0;j<3;j++) ribbon(out,matrix,turn-j*.17-2.6,turn-j*.17,1.28+j*.15,
                                .85+j*.12,.13-j*.03,.12,fade*(.85F-j*.20F));
                    } else {
                        double high=Math.max(0,Math.min(1,(age-3)/3));
                        ribbon(out,matrix,turn-3.9,turn,1.7+high*.1,.55+high*.55,.25,.12+high*.43,fade*.9F);
                        ribbon(out,matrix,turn-3.7,turn-.15,1.9,.55+high*.55,.055,.12+high*.43,fade*.5F);
                    }
                    if(!s.drawn) { LOG.info("rendered caster={} kind={} age={}",entry.getKey(),s.kind,age); s.drawn=true; }
                } finally { stack.m_85849_(); }
            }
        } finally { buffers.m_109912_(RenderType.m_269166_()); }
    }
    private static void ribbon(VertexConsumer out,Matrix4f m,double from,double to,double radius,
                               double height,double width,double tilt,float alpha) {
        for(int k=0;k<36;k++) {
            double a=from+(to-from)*k/36, b=from+(to-from)*(k+1)/36;
            double w=width*Math.pow(Math.sin(Math.PI*(k+.5)/36),.65);
            double[][] q={point(a,radius,height,tilt),point(b,radius,height,tilt),
                    point(b,radius-w,height,tilt),point(a,radius-w,height,tilt)};
            for(int i=0;i<4;i++) vertex(out,m,q[i],alpha);
            for(int i=3;i>=0;i--) vertex(out,m,q[i],alpha);
        }
    }
    private static double[] point(double a,double r,double h,double tilt) {
        return new double[]{Math.sin(a)*r,h+Math.cos(a)*tilt,Math.cos(a)*r};
    }
    private static void vertex(VertexConsumer out,Matrix4f m,double[] p,float alpha) {
        out.m_252986_(m,(float)p[0],(float)p[1],(float)p[2]).m_85950_(.88F,.95F,.89F,alpha).m_5752_();
    }
}
