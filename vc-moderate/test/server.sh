#!/bin/sh
# Throwaway offline Purpur 26.3 + SVC 2.6.25 + Via + VCModerate for the e2e test. server.sh start|stop
set -eu
NAME=vcmod-e2e; DATA=/mnt/toshiba/.mcwork/vcmod-e2e
E2E=$HOME/vcd-call/ss-build/e2e
case "$1" in
start)
  docker rm -f $NAME >/dev/null 2>&1 || true
  mkdir -p $DATA/plugins/voicechat
  rm -f $DATA/plugins/*.jar
  cp $HOME/ss-update/new/voicechat-bukkit-2.6.25.jar $E2E/jars/ViaVersion-*.jar $E2E/jars/ViaBackwards-*.jar $DATA/plugins/
  cp $(ls $HOME/vc-moderate/build/VCModerate-*.jar) $DATA/plugins/
  printf 'port=24498\nvoice_host=\n' > $DATA/plugins/voicechat/voicechat-server.properties
  [ -f $DATA/bukkit.yml ] && sed -i 's/connection-throttle: .*/connection-throttle: -1/' $DATA/bukkit.yml || printf 'settings:\n  connection-throttle: -1\n' > $DATA/bukkit.yml
  [ -f $DATA/purpur.jar ] || cp $HOME/minecraft/data/purpur-26.3-2642.jar $DATA/purpur.jar
  docker run -d --name $NAME --memory 2500m --memory-swap 2500m --cpus 2 -p 127.0.0.1:25611:25565 -p 127.0.0.1:24498:24498/udp -u 1000:1000 -v $DATA:/data \
    -e EULA=TRUE -e TYPE=CUSTOM -e CUSTOM_SERVER=/data/purpur.jar -e ONLINE_MODE=FALSE -e MEMORY=1500M -e ENABLE_RCON=true -e RCON_PASSWORD=e2e \
    -e LEVEL_TYPE=minecraft:flat -e SPAWN_PROTECTION=0 -e ALLOW_FLIGHT=TRUE -e VIEW_DISTANCE=3 itzg/minecraft-server:java25 >/dev/null
  for i in $(seq 1 100); do docker logs $NAME 2>&1 | grep -q 'Done (' && { docker exec $NAME rcon-cli op SvcCarol >/dev/null; echo up; exit 0; }; sleep 3; done
  echo TIMEOUT; docker logs --tail 30 $NAME; exit 1 ;;
stop) docker rm -f $NAME >/dev/null 2>&1 || true ;;
esac
