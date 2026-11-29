#!/bin/bash
# Throwaway SlayerCup integration server (never mc-dev, prod or ~/ts-lonely-test).
#   cup.sh up <ts-jar> [extra-jars...]   copy jars into server/plugins, start, wait for Done and Backfill(startup)
#   cup.sh down | kill | restart | rcon <cmd...> | log
# NAME and PORT can be overridden (defaults cup-test, 25599 on 127.0.0.1). Never use 8080 (qBittorrent).
set -e
cd "$(dirname "$0")"
NAME=${NAME:-cup-test}
PORT=${PORT:-25599}
JARS_FILE=.cup-jars

start() {
  docker run -d --name "$NAME" -p 127.0.0.1:$PORT:25565 -e EULA=TRUE -e TYPE=PURPUR -e VERSION=26.3 -e UID=1000 \
    -e GID=1000 -e MAX_MEMORY=2G -e ONLINE_MODE=FALSE -e LEVEL_TYPE=minecraft:flat -e DIFFICULTY=peaceful \
    -e SKIP_SUDO=true -v "$PWD/server":/data itzg/minecraft-server:java25 >/dev/null
  i=0; until docker logs "$NAME" 2>&1 | grep -q 'Done ('; do sleep 3; i=$((i+1)); [ $i -gt 120 ] && { echo "boot timeout"; exit 1; }; done
  echo "server up ($NAME on 127.0.0.1:$PORT)"
  if ls server/plugins/SlayerCup-*.jar >/dev/null 2>&1; then
    i=0; until docker logs "$NAME" 2>&1 | grep -qE 'SlayerCup.*Backfill\(startup\)'; do sleep 2; i=$((i+1)); [ $i -gt 60 ] && { echo "no Backfill(startup) within 120 s"; exit 1; }; done
    docker logs "$NAME" 2>&1 | grep -E 'SlayerCup.*Backfill\(startup\)' | tail -1
  fi
}

case "$1" in
  up)
    shift
    [ $# -ge 1 ] || { echo "usage: cup.sh up <ts-jar> [extra-jars...]"; exit 1; }
    rm -f server/plugins/TimingSystem*.jar
    printf '%s\n' "$@" > $JARS_FILE
    for j in "$@"; do cp "$j" server/plugins/; done
    if [ -f config.test.yml ] && [ ! -f server/plugins/SlayerCup/config.yml ]; then
      mkdir -p server/plugins/SlayerCup && cp config.test.yml server/plugins/SlayerCup/config.yml
    fi
    start ;;
  down) docker stop -t 30 "$NAME" >/dev/null && docker rm "$NAME" >/dev/null && echo down ;;
  kill) docker kill "$NAME" >/dev/null && docker rm "$NAME" >/dev/null && echo killed ;;
  restart) "$0" down; mapfile -t J < $JARS_FILE; "$0" up "${J[@]}" ;;
  rcon) shift; docker exec "$NAME" rcon-cli "$@" ;;
  log) docker logs "$NAME" 2>&1 ;;
  *) echo "cup.sh up|down|kill|restart|rcon|log"; exit 1 ;;
esac
