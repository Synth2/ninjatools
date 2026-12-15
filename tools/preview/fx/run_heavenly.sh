#!/bin/bash
# Compiles HeavenlyFx (the game's own geometry) with the offline renderer and writes the preview sheets.
set -e
N=~/Documents/ninjatools-src; B=$N/.build/hdpreview
rm -rf $B; mkdir -p $B $N/tools/preview/output
javac -nowarn -d $B $N/src/net/homer/ninjatools/ShurikenFx.java $N/src/net/homer/ninjatools/HeavenlyFx.java $N/tools/preview/fx/ShurikenPreview.java $N/tools/preview/fx/HeavenlyPreview.java
java -Djava.awt.headless=true -cp $B net.homer.ninjatools.HeavenlyPreview $N/tools/preview/output
