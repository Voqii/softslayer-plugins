History up to Dino 1.0.5 was imported from the original `ddr-expansion` repo (branch `ddr-game`).
`build.sh` expects a CustomFishing 2.3.28+ jar (`CF_JAR=`) and the server's libraries (`LIBS=`).
CustomFishing 2.3.26 is disabled on MC 26.3. Build upstream main (2.3.28+, Sparrow-Heart with r26_3) instead.

DDR 1.1.0 / Dino 1.1.0 (Bedrock mode) was applied as a patch (`git am --directory`), because the history here and in the
original repo no longer share commits after a history rewrite, so `git subtree pull` can't find a common base.
