#!/bin/sh
# boot.sh: (re)starts throwaway pt-test with the current PlayerTitles jar, runs $TEST (default t.js)
set -e
cd "$(dirname "$0")"
docker rm -f pt-test >/dev/null 2>&1 || true
rm -f server/plugins/PlayerTitles*.jar && cp ../target/PlayerTitles-1.1.0.jar server/plugins/
docker run -d --memory 3g --name pt-test -e EULA=TRUE -e TYPE=PURPUR -e VERSION=26.3 -e UID=1000 -e GID=1000 -e MAX_MEMORY=2G \
  -e ONLINE_MODE=FALSE -e LEVEL_TYPE=minecraft:flat -e DIFFICULTY=peaceful -e SKIP_SUDO=true -v "$PWD/server":/data itzg/minecraft-server:java25 >/dev/null
i=0; until docker logs pt-test 2>&1 | grep -q 'Done ('; do sleep 3; i=$((i+1)); [ $i -gt 120 ] && { echo boot timeout; exit 1; }; done
docker logs pt-test 2>&1 | grep -E "PlayerTitles|ERROR" | cut -c1-160 | head
sleep 2
H=$(docker inspect -f '{{range .NetworkSettings.Networks}}{{.IPAddress}}{{end}}' pt-test)
NODE_PATH=$HOME/mc-dialog-probe/node_modules timeout 200 node ${TEST:-t.js} "$H"; R=$?
[ -n "$KEEP" ] || docker rm -f pt-test >/dev/null
exit $R
