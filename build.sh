#!/bin/bash
# usage: build.sh <version>  — compiles ninjatools-src into ninjatools-<version>.jar and installs it in the Prism instance "e (1)" (folder e1)/mods
set -e
V=$1; N=~/Documents/ninjatools-src; S=$N/.build
L=~/.var/app/org.prismlauncher.PrismLauncher/data/PrismLauncher/libraries; F=$L/net/minecraftforge/forge/1.20.1-47.4.28; I=~/.var/app/org.prismlauncher.PrismLauncher/data/PrismLauncher/instances/e1/minecraft
CP="$F/forge-1.20.1-47.4.28-client.jar:$L/net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612.114412-srg.jar:$F/forge-1.20.1-47.4.28-universal.jar:$I/mods-backup/AHZNB_shinobicraft-1.20.1-0.3.2-wip261021.jar.orig:$N/libs/player-animation-lib-forge-1.0.2-rc1+1.20.jar"
for j in $(find $L/com/mojang $L/net/minecraftforge $L/cpw $L/org/slf4j $L/com/google $L/it/unimi $L/io/netty $L/org/joml $L/org/apache/logging $L/org/lwjgl $L/com/electronwill $L/org/jetbrains -name '*.jar' 2>/dev/null | grep -v '/net/minecraftforge/forge/'); do CP="$CP:$j"; done
rm -rf $S/out; mkdir -p $S/out
javac --release 17 -nowarn -proc:none -cp "$CP" -d $S/out $(find $N/src -name '*.java')
python3 -I - "$S/out" $N/res $N/ninjatools-$V.jar <<'PY'
import sys,os,zipfile
out,res,jar=sys.argv[1:]
with zipfile.ZipFile(jar,'w',zipfile.ZIP_DEFLATED) as z:
    z.write(os.path.join(res,'META-INF/MANIFEST.MF'),'META-INF/MANIFEST.MF')
    seen=set()
    for base in (res,out):
        for r,_,fs in os.walk(base):
            for f in fs:
                p=os.path.join(r,f); a=os.path.relpath(p,base)
                if a!='META-INF/MANIFEST.MF': z.write(p,a)
            # Folder entries too (ShinobiCraft finds assets/<mod>/taijutsu as a folder inside the jar).
            for d in _:
                rel=os.path.relpath(os.path.join(r,d),base)+'/'
                if rel not in seen: seen.add(rel); z.writestr(rel,'')
PY
for o in $N/ninjatools-*.jar; do [ "$o" != "$N/ninjatools-$V.jar" ] && mv "$o" $N/old/; done
# rm then cp, never cp over: a running game keeps reading the old jar it has open, and the new one loads next launch.
rm -f "$I"/mods/ninjatools-*.jar; cp $N/ninjatools-$V.jar "$I"/mods/
ls "$I"/mods | grep ninjatools
