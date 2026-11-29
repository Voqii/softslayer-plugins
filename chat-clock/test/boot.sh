#!/bin/sh
# boot.sh: throwaway cc-test server (Purpur 26.3 + IC + EssentialsXChat + ChatClock), runs $TEST (default t.js)
set -e
cd "$(dirname "$0")"
docker rm -f cc-test >/dev/null 2>&1 || true
rm -f server/plugins/ChatClock*.jar && cp ../target/ChatClock-*.jar server/plugins/
docker run -d --memory 3g --name cc-test -e EULA=TRUE -e TYPE=PURPUR -e VERSION=26.3 -e UID=1000 -e GID=1000 -e MAX_MEMORY=2G \
  -e ONLINE_MODE=FALSE -e LEVEL_TYPE=minecraft:flat -e DIFFICULTY=peaceful -e SKIP_SUDO=true -v "$PWD/server":/data itzg/minecraft-server:java25 >/dev/null
i=0; until docker logs cc-test 2>&1 | grep -q 'Done ('; do sleep 3; i=$((i+1)); [ $i -gt 120 ] && { echo boot timeout; exit 1; }; done
docker logs cc-test 2>&1 | grep -E "ChatClock|Essentials|InteractiveChat|ERROR" | cut -c1-160 | head
sleep 2
H=$(docker inspect -f '{{range .NetworkSettings.Networks}}{{.IPAddress}}{{end}}' cc-test)
NODE_PATH=$HOME/mc-dialog-probe/node_modules timeout 200 node ${TEST:-t.js} "$H"; R=$?
[ -n "$KEEP" ] || docker rm -f cc-test >/dev/null
exit $R
