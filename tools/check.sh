#!/bin/bash
# Compile-only check (no jar, no install): prints the class count, or the errors.
N=~/Documents/ninjatools-src; S=/tmp/claude-1000/ntcheck
L=~/.var/app/org.prismlauncher.PrismLauncher/data/PrismLauncher/libraries; F=$L/net/minecraftforge/forge/1.20.1-47.4.28; I=~/.var/app/org.prismlauncher.PrismLauncher/data/PrismLauncher/instances/e1/minecraft
CP="$F/forge-1.20.1-47.4.28-client.jar:$L/net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612.114412-srg.jar:$F/forge-1.20.1-47.4.28-universal.jar:$I/mods-backup/AHZNB_shinobicraft-1.20.1-0.3.2-wip261021.jar.orig:$N/libs/player-animation-lib-forge-1.0.2-rc1+1.20.jar"
for j in $(find $L/com/mojang $L/net/minecraftforge $L/cpw $L/org/slf4j $L/com/google $L/it/unimi $L/io/netty $L/org/joml $L/org/apache/logging $L/org/lwjgl $L/com/electronwill $L/org/jetbrains -name '*.jar' 2>/dev/null | grep -v '/net/minecraftforge/forge/'); do CP="$CP:$j"; done
rm -rf $S; mkdir -p $S
javac --release 17 -nowarn -proc:none -cp "$CP" -d $S $(find $N/src -name '*.java') 2>&1 | grep -v "^Note:"
find $S -name '*.class' | wc -l
