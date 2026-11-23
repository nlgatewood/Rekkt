# Rekkt

A multi-user dungeon (MUD) written in Java. Players connect with a telnet client, create a character, and explore
**the Vale of Rekkt**: the village of Thornwick, the goblin-infested Whispering Woods, and the Forgotten Crypt
beneath the old well.

## Playing

**In a browser:** open `http://<server-ip>:4080/` (at home: http://192.168.1.76:4080/). It works on phones too,
with tap buttons for movement. Use the up/down arrows for command history.

**With a telnet or MUD client:**

```
telnet <server-ip> 4040
```

Any telnet client works (`telnet`, PuTTY in "Telnet" mode, or a MUD client like Mudlet). On first connect, pick a
name and password to create a character; characters are saved in PostgreSQL. Browser and telnet players share
the same world and can see and talk to each other.

Type `help` in-game for the full command list. The basics:

| Command | What it does |
|---|---|
| `n` `s` `e` `w` `u` `d` | Move (or `go north`) |
| `look`, `look <thing>` | Look around / examine an item, creature or player |
| `take <item>`, `take all`, `drop <item>` | Pick up / put down |
| `inventory` (`i`), `score` | Your stuff / your character |
| `wield <weapon>`, `eat`/`drink`/`use <item>` | Equip and consume |
| `talk <npc>`, `list`, `buy`, `sell` | Townsfolk and shops |
| `say`, `tell <name>`, `shout`, `emote`, `give <item> <name>`, `who` | Interact with other players |
| `kill <creature>`, `flee` | Combat (rounds happen every 2 seconds) |
| `save`, `color`, `quit` | |

**The adventure:** gear up in Thornwick, hunt in the woods, defeat Gruk the goblin chieftain, take his rusted key,
and descend beneath the Old Well to face the Skeletal Warlord.

## Running it

Requires a JDK 17+ (`openjdk-17-jdk-headless`) and the PostgreSQL JDBC driver (`libpostgresql-jdbc-java`).

```
./build.sh            # compile to build/rekkt.jar
./run.sh              # run the multiplayer server (reads rekkt.properties)
./run.sh local        # single player in this terminal, nothing saved (good for testing content)
```

Configuration lives in `rekkt.properties` (git-ignored, contains the DB password). See `rekkt.properties.example`.

### As a service (how it runs on this server)

The server runs as the `rekkt` systemd unit (`deploy/rekkt.service`, installed to `/etc/systemd/system/`):

```
sudo systemctl status rekkt
sudo systemctl restart rekkt       # after ./build.sh, to pick up changes
journalctl -u rekkt -f             # logs: logins, errors
```

Restarting saves everyone and tells connected players. Players are also autosaved every 5 minutes and on logout.

### Security setup

- **Dedicated account.** The service runs as the `rekkt` system user: no login shell, no home directory, no sudo.
  It can read the jar and its config, and nothing else is writable. The unit file also sandboxes it
  (`NoNewPrivileges`, read-only filesystem, no access to `/home`, private `/tmp`, and more).
  `systemd-analyze security rekkt` rates it 1.5 "OK".
- **Config file access.** `rekkt.properties` is readable only by you and the `rekkt` user, via an ACL. If you
  recreate the file and the service fails with a database login error, run:
  `setfacl -m u:rekkt:r,g::---,m::r rekkt.properties`
- **IPv4 only.** Java runs with `-Djava.net.preferIPv4Stack=true` because the Pi has public IPv6 addresses.
  On IPv4 the game is reachable only on your LAN unless you forward ports on the router.
- **Limits:**
  - At most 5 connections per IP (`server.maxConnectionsPerAddress`).
  - Login must finish within 2 minutes.
  - Wrong passwords slow down (up to 10s), and an IP is blocked for 15 minutes after 10 failures.
  - At most 3 new characters per IP per hour.
  - At most 2 password hashes are computed at once.
- **Not encrypted.** Telnet and the web client send passwords in plain text. That's fine at home; add TLS
  (e.g. nginx with HTTPS in front of port 4080) before exposing the game to the internet. Behind a proxy, every
  client appears as 127.0.0.1, so raise the per-IP limit at that point.

### Database

Uses its own database `rekkt` owned by role `rekkt` on the local PostgreSQL. It is separate from the other apps'
databases. Tables are created automatically on startup; see `deploy/schema.sql`.

## Adding content

All world content is XML under `src/rekkt/lib/`. Rebuild and restart after editing.

- `maps/world.xml` lists the zone files, the start room and the respawn room.
- `maps/<zone>.xml` defines rooms: description, `<exit id="north">1002</exit>` (add `key="K001"` to lock it),
  `<item>ID</item>` for items that start there, and `<npc>ID</npc>` for creatures that live there.
  Room ids must be unique across all zones; exits can cross zones.
- `items/items.xml` holds item types `misc`, `weapon`, `food`, `drink`, `container`, `key`. `<fixed>true</fixed>` = scenery.
- `npcs/npcs.xml` holds townsfolk and monsters: hp, damage, xp, gold, `hostile`/`aggressive`/`wanders`, dialogue
  lines, shop stock and loot tables.
- `command/` holds the valid commands and aliases (`n` -> `north`, `get` -> `take`...).

The server validates references at startup (unknown room/item/NPC ids are fatal with a clear message), so typos
show up immediately in `journalctl -u rekkt`.

## Code layout

```
src/rekkt/
  Main.java                    entry point (server | local)
  engine/GameEngine.java       world state, game tick (combat, respawns, regen, autosave), login/logout
  engine/command/              Parser, CommandValidator (XML), CommandHandler (all commands)
  engine/characters/           Character, Player, Npc, NpcCatalog
  engine/items/                Item + Weapon/Consumable/Container/Key/Misc, ItemCatalog
  engine/maps/                 WorldMap, Zone, Room, Exit, Spawn
  engine/session/GameSession   per-connection login + command loop
  net/                         GameServer (listeners), TelnetConnection, WebSocketConnection,
                               WebHandler (serves the browser page + WebSocket upgrade), ConsoleConnection
  lib/web/index.html           the browser client (single self-contained page)
  persistence/                 PlayerStore -> PostgresPlayerStore / MemoryPlayerStore
```

The browser client needs no extra software: the game serves the page and the WebSocket itself on port 4080
(standard library only). There is no HTTPS yet. For use outside your home network, put nginx in front with TLS and
proxy a path such as `/rekkt/` to port 4080 with the WebSocket `Upgrade` headers. The page uses relative URLs, so
it works under a path prefix.

Each connection has its own thread. All game-state changes happen while holding the engine's single lock, and
output goes through a bounded per-connection queue, so a slow client can't stall the game.
