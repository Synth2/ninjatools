package net.homer.ninjatools;

public final class WindRasenshurikenTest {
    public static void main(String[] args) {
        for(float raw:new float[]{-.5F,0F,.1F,1F,2F,4F,100F,Float.NaN,Float.POSITIVE_INFINITY}) {
            float p=WindRasenshurikenLogic.power(raw);
            check(Float.isFinite(p)&&p>=.1F&&p<=4F,"Bounded input power");
            float prior=0,spent=0;
            int pulses=0;
            for(int age=0;age<=WindRasenshurikenLogic.IMPACT;age++) {
                float r=WindRasenshurikenLogic.radius(p,age);
                check(Float.isFinite(r)&&r>=prior&&r<=WindRasenshurikenLogic.maxRadius(p),"Monotonic bounded sphere");
                prior=r;
                if(WindRasenshurikenLogic.pulse(age)>=0) {
                    pulses++;spent+=WindRasenshurikenLogic.remainingDamage(p,spent);
                }
            }
            check(pulses==4,"Exactly four pulses");
            check(spent<=WindRasenshurikenLogic.totalDamage(p)+.0001F,"Per-target damage cap");
            check(WindRasenshurikenLogic.remainingDamage(p,spent)<.0001F,"No further damage after cap");
            check(WindRasenshurikenLogic.radius(p,0)==0&&WindRasenshurikenLogic.radius(p,3)==0,"Compression before expansion");
        }
        check(WindRasenshurikenLogic.regular(true,false,false,true,false,1084874495),"Regular selected");
        check(!WindRasenshurikenLogic.regular(false,false,false,true,false,1084874495),"Custom subclass excluded");
        check(!WindRasenshurikenLogic.regular(true,false,false,true,true,1084874495),"Sage/TSB excluded before post-spawn recolor");
        check(!WindRasenshurikenLogic.regular(true,false,true,true,false,1084874495),"Tagged variants excluded");
        check(!WindRasenshurikenLogic.regular(true,true,false,true,false,1084874495),"Saved casts excluded");
        check(!WindRasenshurikenLogic.regular(true,false,false,false,false,1084874495),"NPC casts excluded");
        check(!WindRasenshurikenLogic.regular(true,false,false,true,false,42),"Recolored casts excluded");
        check(WindRasenshurikenLogic.insideSphere(1,1,1,2),"Body box intersects sphere");
        check(!WindRasenshurikenLogic.insideSphere(2,2,2,2),"Box corner outside sphere");
        check(WindRasenshurikenLogic.insideSphere(0,0,0,0),"Contact at centre");
        System.out.println("PASS: variant isolation, finite power, four capped pulses, compression/expansion, spherical hit geometry");
    }
    static void check(boolean condition,String message) {if(!condition)throw new AssertionError(message);}
}
