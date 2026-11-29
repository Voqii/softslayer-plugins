# VPNGate 1.1.0

New accounts must join **once** from a real connection (not a VPN, proxy or hosting network) before they can use a VPN.
After that one real join they can use a VPN freely. Every alt therefore shows its real IP at least once, so LiteBans IP bans
and `/alts` catch ban evaders who normally hide behind a VPN. Ours, no upstream.

- Network lookups are offline, from the DB-IP Lite ASN database (IP data by DB-IP, db-ip.com, CC BY 4.0) bundled in the jar
  and unpacked to `plugins/VPNGate/`. With `auto-update-database: true` it fetches the new monthly file once a day and keeps
  the old one on failure (`/vpngate updatedb` forces a check).
- A network counts as VPN/hosting if its owner name matches `vpn-network-keywords`, its ASN is in `vpn-asns`, or the IP is in
  `extra-vpn-ranges`; `allow-asns` / `allow-ranges` win over all of that. The shipped lists were checked against every
  network in production's join logs: no residential players were flagged.
- `grandfather-existing-players: true`: accounts that had played before VPNGate was installed get in on a VPN without verifying.
- `block-mode: kick` (default): a blocked account is let in for one tick and then `kick-command` runs from console
  (`litebans:kick -s %player% %reason%`), the same way AcceptTheRules kicks, so staff see a silent LiteBans kick and it's
  in `/history`. Join/quit messages are suppressed and the join never counts as verification. `block-mode: prelogin` refuses
  the login with `kick-message` instead and only `vpngate.notify` staff get an alert.
- `log-joins: true` writes every join to `plugins/VPNGate/joins.csv` (time, name, uuid, ip, network, result). That file and
  `data.yml` are player data: never commit or share them.

Commands (`/vpngate`, alias `/vpng`, permission `vpngate.admin`, op): `check <player>`, `lookup <ip>`, `allow <player>` (may use
a VPN without verifying), `require <player>` (must verify again, removes grandfathering), `reload`, `updatedb`.
`vpngate.notify` gets block alerts, `vpngate.seeips` sees real IPs in `check`.

## Build

The database isn't in git (about 10 MB). Download the current month's file first:

    curl -fL https://download.db-ip.com/free/dbip-asn-lite-$(date +%Y-%m).mmdb.gz | gunzip > src/main/resources/dbip-asn-lite.mmdb
    docker run --rm -u $(id -u):$(id -g) -v "$PWD":/w -w /w maven:3.9-eclipse-temurin-25 mvn -q -B -Dmaven.repo.local=/w/.m2 package

Install `target/VPNGate-1.1.0.jar` (maxmind-db is shaded in), not `original-`. `BUNDLED_DB_MONTH` in `VPNGate.java` is the
month the bundled file is from; bump it with a new file so the first start doesn't download the same month again.
`test/kick.js` is the scripted-bot check used for the kick mode (needs a throwaway server with LiteBans).

## Status (2026-11-29)

Production runs 1.0.0 (prelogin blocking; seen 2026-11-23). 1.1.0 adds the LiteBans silent-kick mode and is a jar-only
swap; the old config works because the new keys default from the jar. Tested on a throwaway 26.3 server with LiteBans and
EssentialsX: block, verify, require, allow, grandfathering, staff alerts, refused joins not counting as verified.
