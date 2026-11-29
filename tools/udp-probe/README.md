# UdpProbe 1.0.0 (diagnostic)

Answers "can this server get UDP replies from the internet, and on which ports?". `/udpprobe [port ...]` (permission
`udpprobe.use`, op) sends a STUN binding request to public STUN servers (Google, Cloudflare), once from a random local port
and once from each port given (default: the server's own port, free for UDP since Minecraft uses TCP), and reports which
got an answer.

It found why voicechat-discord couldn't reach Discord voice on production: the host's DDoS filter only lets UDP replies in
on the server's assigned ports (random port timed out, server port answered), so the bridge now binds a configured port
(see `voicechat-discord/SS-FORK.md`). Run it again after a host move or before setting `udp_port` on a bridge bot.
With `enable-query=true` the query listener holds UDP on the server port, so pick another assigned port.

Build: `LIBS=/path/to/server/libraries ./build.sh` (JDK 25 container) -> `build/UdpProbe-1.0.0.jar`. Remove it when done.
