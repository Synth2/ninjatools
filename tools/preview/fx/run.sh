#!/bin/bash
# Compiles ShurikenFx (the game's own geometry code) with the offline renderer and writes the preview sheets.
set -e
N=~/Documents/ninjatools-src; B=$N/.build/fxpreview
rm -rf $B; mkdir -p $B $N/tools/preview/output
javac -nowarn -d $B $N/src/net/homer/ninjatools/ShurikenFx.java $N/tools/preview/fx/ShurikenPreview.java
java -Djava.awt.headless=true -cp $B net.homer.ninjatools.ShurikenPreview $N/tools/preview/output
