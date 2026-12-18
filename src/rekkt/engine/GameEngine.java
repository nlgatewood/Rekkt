package rekkt.engine;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.HashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import rekkt.engine.characters.Character;
import rekkt.engine.characters.Group;
import rekkt.engine.characters.Npc;
import rekkt.engine.characters.NpcCatalog;
import rekkt.engine.characters.Player;
import rekkt.engine.command.Command;
import rekkt.engine.command.CommandHandler;
import rekkt.engine.command.Parser;
import rekkt.engine.items.ArmorItem;
import rekkt.engine.items.Item;
import rekkt.engine.items.ItemCatalog;
import rekkt.engine.items.WeaponItem;
import rekkt.engine.maps.Exit;
import rekkt.engine.maps.MapRenderer;
import rekkt.engine.maps.Room;
import rekkt.engine.maps.WorldMap;
import rekkt.engine.quests.Quest;
import rekkt.engine.quests.QuestCatalog;
import rekkt.engine.session.LoginLimiter;
import rekkt.engine.util.Log;
import rekkt.engine.util.Text;
import rekkt.net.Connection;
import rekkt.persistence.PlayerRecord;
import rekkt.net.WebSocketConnection;
import rekkt.persistence.PlayerStore;
import rekkt.persistence.QuestState;
import rekkt.persistence.StoreException;

/**
 *
 * @author nlgatewood
 * @Description The running game. Owns the world and the online players, runs
 * 				the game tick (combat, respawns, regen) and executes commands.
 *
 * 				Threading: every session thread and the tick thread mutate
 * 				game state only while holding 'lock'. Output is buffered per
 * 				player and flushed to non-blocking connection queues.
 *
 */

public class GameEngine {

	public static final int TICK_SECONDS = 2;
	public static final int STARTING_HP = 30;
	public static final int STARTING_GOLD = 20;
	public static final List<String> STARTING_ITEMS = List.of("W001", "F001", "F001", "F003");
	public static final String STARTING_WEAPON = "W001";

	private static final int REGEN_EVERY_TICKS = 3;			//6s
	private static final int ITEM_RESET_EVERY_TICKS = 150;	//5 min
	private static final int AUTOSAVE_EVERY_TICKS = 150;	//5 min
	private static final int MISS_CHANCE = 15;
	private static final int WANDER_CHANCE = 4;
	private static final long ARRIVAL_GRACE_MS = 2500;	//aggressive monsters wait this long before attacking a newcomer
	private static final int REST_MULTIPLIER = 3;			//resting heals this many times faster
	private static final int GROUP_BONUS_PERCENT = 20;		//extra xp per additional group member present

	private final Object lock = new Object();
	private final WorldMap world;
	private final ItemCatalog itemCatalog;
	private final NpcCatalog npcCatalog;
	private final QuestCatalog questCatalog;
	private final PlayerStore store;
	private final Parser parser;
	private final CommandHandler handler;
	private final Map<String,Player> online = new LinkedHashMap<String,Player>();
	private final Random rng = new Random();
	private final ScheduledExecutorService ticker;
	private final ExecutorService saver;
	private final Map<String,PlayerRecord> snapshots = new HashMap<String,PlayerRecord>();	//guarded by lock
	private final LoginLimiter loginLimiter = new LoginLimiter();
	private long tickCount;

	/*---------------------------------------------------------------------
	 * CONSTRUCTOR - Load all game data and populate the world
	 *---------------------------------------------------------------------*/
	public GameEngine(PlayerStore store) {

		this.store = store;
		itemCatalog = new ItemCatalog("/rekkt/lib/items/items.xml");
		npcCatalog = new NpcCatalog("/rekkt/lib/npcs/npcs.xml");
		world = new WorldMap();
		world.populate(itemCatalog, npcCatalog);

		for(String id : npcCatalog.getShopItemIds()) {
			requireItem(id, "a shop");
		}
		for(String id : npcCatalog.getLootItemIds()) {
			requireItem(id, "NPC loot");
		}
		for(String id : STARTING_ITEMS) {
			requireItem(id, "starting items");
		}

		questCatalog = new QuestCatalog("/rekkt/lib/quests/quests.xml");
		for(Quest q : questCatalog.all()) {
			if(!npcCatalog.has(q.giverId())) {
				throw new IllegalStateException("Quest " + q.id() + " has unknown giver " + q.giverId());
			}
			if(q.isKill() && !npcCatalog.has(q.targetId())) {
				throw new IllegalStateException("Quest " + q.id() + " targets unknown npc " + q.targetId());
			}
			if(q.isCollect()) {
				requireItem(q.targetId(), "quest " + q.id());
			}
			if(q.rewardItemId() != null) {
				requireItem(q.rewardItemId(), "quest " + q.id() + " reward");
			}
		}

		parser = new Parser();
		handler = new CommandHandler(this);

		ticker = Executors.newSingleThreadScheduledExecutor(r -> daemon(r, "rekkt-tick"));
		saver = Executors.newSingleThreadExecutor(r -> daemon(r, "rekkt-save"));
	}

	private void requireItem(String id, String where) {

		if(itemCatalog.peek(id) == null) {
			throw new IllegalStateException("Unknown item " + id + " referenced in " + where);
		}
	}

	private static Thread daemon(Runnable r, String name) {

		Thread t = new Thread(r, name);
		t.setDaemon(true);
		return t;
	}

	public void start() {

		ticker.scheduleAtFixedRate(this::safeTick, TICK_SECONDS, TICK_SECONDS, TimeUnit.SECONDS);
	}

	/*=====================================================================
	 * LOGIN / LOGOUT
	 *=====================================================================*/

	/*---------------------------------------------------------------------
	 * newRecord(name, hash) - A fresh level 1 character
	 *---------------------------------------------------------------------*/
	public PlayerRecord newRecord(String name, String passwordHash) {

		return new PlayerRecord(0, name, passwordHash, world.getStartRoomId(), 1, 0, STARTING_HP, STARTING_HP,
				STARTING_GOLD, STARTING_WEAPON, STARTING_ITEMS, true, List.of(), List.of());
	}

	/*---------------------------------------------------------------------
	 * enterWorld(record, conn) - Put a character in the world. If they're
	 * 		already online (e.g. dropped connection), take over that body.
	 *---------------------------------------------------------------------*/
	public Player enterWorld(PlayerRecord rec, Connection conn, boolean isNew) {

		synchronized(lock) {

			Player existing = online.get(key(rec.name()));

			if(existing != null) {

				Connection old = existing.getConnection();
				existing.setConnection(conn);

				if(old != null) {
					old.send("\n{R}Your character has been claimed by a new connection. Goodbye.{x}\n");
					old.close();
				}
				existing.send("{Y}You reconnect to your body.{x}\n");
				existing.getRoom().broadcast(existing.getName() + " blinks, as if waking from a daydream.", existing);
				existing.send(existing.getRoom().describe(existing));
				flushAll();
				Log.info(rec.name() + " reconnected from " + conn.getRemoteAddress());
				return existing;
			}

			//The record was loaded from the DB before the password prompt and may
			//be stale; prefer the newest in-memory snapshot if we have one.
			Player p = fromRecord(snapshots.getOrDefault(key(rec.name()), rec));
			p.setConnection(conn);
			online.put(key(p.getName()), p);

			Room room = world.getRoom(rec.roomId());
			if(room == null) {
				room = world.getStartRoom();
			}
			place(p, room);

			for(Player other : online.values()) {
				if(other != p && other.getRoom() != room) {
					other.send("{c}[Realm] " + p.getName() + " has entered the realm.{x}");
				}
			}
			room.broadcast(p.getName() + " appears in a shimmer of light.", p);

			if(isNew) {
				p.send("{Y}Welcome to " + world.getName() + ", " + p.getName() + "!{x}");
				p.send("Type {W}help{x} for a list of commands. Try {W}look{x}, {W}n/s/e/w{x}, {W}take{x} and {W}talk{x}.\n");
			}
			else {
				p.send("{Y}Welcome back, " + p.getName() + ".{x}\n");
			}
			p.send(room.describe(p));
			flushAll();
			Log.info(p.getName() + " entered the world from " + conn.getRemoteAddress() + " (" + online.size() + " online)");
			return p;
		}
	}

	/*---------------------------------------------------------------------
	 * leaveWorld(player, conn) - Remove from the world and save. Does
	 * 		nothing if another connection has since taken over this player.
	 *---------------------------------------------------------------------*/
	public void leaveWorld(Player p, Connection conn, boolean voluntary) {

		synchronized(lock) {

			if(p.getConnection() != conn) {
				return;
			}

			stopCombat(p);
			queueSave(p);
			online.remove(key(p.getName()));
			detachSocial(p);

			Room room = p.getRoom();
			if(room != null) {
				room.removeOccupant(p);
				room.broadcast(p.getName() + (voluntary ? " fades from the realm." : " flickers and fades away."));
			}
			for(Player other : online.values()) {
				if(other.getRoom() != room) {
					other.send("{c}[Realm] " + p.getName() + " has left the realm.{x}");
				}
			}
			p.setRoom(null);
			p.setConnection(null);
			flushAll();
			Log.info(p.getName() + " left the world (" + online.size() + " online)");
		}
	}

	/*---------------------------------------------------------------------
	 * detachSocial(p) - A player is leaving: stop followers, leave group
	 *---------------------------------------------------------------------*/
	private void detachSocial(Player p) {

		p.setFollowing(null);
		p.setPendingInviter(null);
		p.setResting(false);

		for(Player other : online.values()) {
			if(other.getFollowing() == p) {
				other.setFollowing(null);
				other.send("You stop following " + p.getName() + ".");
			}
			if(other.getPendingInviter() == p) {
				other.setPendingInviter(null);
			}
		}
		leaveGroup(p, p.getName() + " has left the realm and the group.");
	}

	/*---------------------------------------------------------------------
	 * leaveGroup(p, notice) - Remove p from its group; a group of one
	 * 		is disbanded. Caller holds the lock.
	 *---------------------------------------------------------------------*/
	public void leaveGroup(Player p, String notice) {

		Group g = p.getGroup();
		if(g == null) {
			return;
		}
		boolean wasLeader = g.isLeader(p);
		g.remove(p);
		g.send("{G}[Group] " + notice + "{x}", null);

		if(g.size() == 1) {
			Player last = g.getLeader();
			g.remove(last);
			last.send("{G}[Group] Your group has disbanded.{x}");
		}
		else if(wasLeader && g.getLeader() != null) {
			g.send("{G}[Group] " + g.getLeader().getName() + " now leads the group.{x}", null);
		}
	}

	/*---------------------------------------------------------------------
	 * execute(player, conn, line) - Run one line of input. Returns false
	 * 		when the session should end.
	 *---------------------------------------------------------------------*/
	public boolean execute(Player p, Connection conn, String line) {

		synchronized(lock) {

			if(p.getConnection() != conn) {
				return false;
			}

			p.onInput();
			boolean keepGoing = true;
			line = Text.sanitizeInput(line);	//no terminal escapes / invisible chars, from any client type

			try {
				Command command = parser.createCommand(line);
				if(command != null) {
					keepGoing = handler.handle(p, command);
				}
			}
			catch(RuntimeException e) {
				Log.error("Command '" + line + "' from " + p.getName() + " failed", e);
				p.send("{R}Something went wrong with that command.{x}");
			}

			if(!keepGoing) {
				p.flush(false);	//goodbye message, no prompt
			}
			flushAll();
			return keepGoing;
		}
	}

	/*---------------------------------------------------------------------
	 * flushAll() - Send buffered output to every online player
	 *---------------------------------------------------------------------*/
	public void flushAll() {

		for(Player p : online.values()) {
			p.flush();
			sendStatus(p);
		}
	}

	/*---------------------------------------------------------------------
	 * sendStatus(p) - Web clients get a side panel: HP, group and minimap.
	 * 		Sent only when something in it changed.
	 *---------------------------------------------------------------------*/
	private void sendStatus(Player p) {

		Connection conn = p.getConnection();
		if(conn == null || !conn.wantsStatus() || p.getRoom() == null) {
			return;
		}

		StringBuilder sb = new StringBuilder("{\"t\":\"status\",\"hp\":").append(p.getHp())
				.append(",\"max\":").append(p.getMaxHp())
				.append(",\"room\":").append(WebSocketConnection.jsonQuote(p.getRoom().getName()))
				.append(",\"group\":[");

		Group g = p.getGroup();
		if(g != null) {
			boolean first = true;
			for(Player m : g.getMembers()) {
				sb.append(first ? "" : ",").append("{\"n\":").append(WebSocketConnection.jsonQuote(m.getName()))
				  .append(",\"hp\":").append(m.getHp()).append(",\"max\":").append(m.getMaxHp())
				  .append(",\"lead\":").append(g.isLeader(m))
				  .append(",\"here\":").append(m.getRoom() == p.getRoom())
				  .append(",\"fight\":").append(m.getFighting() != null).append('}');
				first = false;
			}
		}
		sb.append("],\"map\":[");
		boolean first = true;
		for(String line : MapRenderer.render(p, world, false)) {
			sb.append(first ? "" : ",").append(WebSocketConnection.jsonQuote(line));
			first = false;
		}
		sb.append("]}");

		String json = sb.toString();
		if(!json.equals(p.getLastStatus())) {
			p.setLastStatus(json);
			conn.sendStatus(json);
		}
	}

	/*=====================================================================
	 * MOVEMENT
	 *=====================================================================*/

	public void place(Character c, Room room) {

		room.addOccupant(c);
		c.setRoom(room);
		if(c instanceof Player) {
			((Player) c).setArrivedAt(System.currentTimeMillis());
		}
	}

	/*---------------------------------------------------------------------
	 * moveCharacter(c, exit) - Move through an exit, telling both rooms
	 *---------------------------------------------------------------------*/
	public Room moveCharacter(Character c, Exit exit) {

		Room from = c.getRoom();
		Room to = world.getRoom(exit.targetRoomId());

		from.removeOccupant(c);
		from.broadcast(Text.cap(c.getName()) + " leaves " + exit.direction() + ".");
		to.broadcast(Text.cap(c.getName()) + " arrives from " + arrivalFrom(exit.direction()) + ".");
		place(c, to);

		if(c instanceof Player) {
			//Remember the way back, if there is one, so fleeing can retrace your steps
			String back = reverse(exit.direction());
			Exit backExit = back == null ? null : to.getExit(back);
			((Player) c).setBackDirection(backExit != null && backExit.targetRoomId().equals(from.getId()) ? back : null);
		}

		return to;
	}

	public static String reverse(String dir) {

		switch(dir) {
			case "north": return "south";
			case "south": return "north";
			case "east":  return "west";
			case "west":  return "east";
			case "up":    return "down";
			case "down":  return "up";
			default:      return null;
		}
	}

	private static String arrivalFrom(String dir) {

		switch(dir) {
			case "north": return "the south";
			case "south": return "the north";
			case "east":  return "the west";
			case "west":  return "the east";
			case "up":    return "below";
			case "down":  return "above";
			default:      return "somewhere";
		}
	}

	/*=====================================================================
	 * COMBAT
	 *=====================================================================*/

	/*---------------------------------------------------------------------
	 * startCombat(player, npc) - Player attacks; first blow lands now
	 *---------------------------------------------------------------------*/
	public void startCombat(Player p, Npc n) {

		p.setResting(false);
		p.setFighting(n);
		if(n.getFighting() == null) {
			n.setFighting(p);
		}
		p.send("{R}You attack " + n.getName() + "!{x}");
		p.getRoom().broadcast(p.getName() + " attacks " + n.getName() + "!", p);
		attack(p, n);
	}

	/*---------------------------------------------------------------------
	 * bash(p, npc) - Shield-bash/shoulder-charge: a heavy blow that can
	 * 		stun the target so it loses its next attack
	 *---------------------------------------------------------------------*/
	public void bash(Player p, Npc n) {

		Room room = p.getRoom();

		if(rng.nextInt(100) < 30) {
			p.send("{y}You lunge at " + n.getName() + " but stumble past!{x}");
			room.broadcast(p.getName() + " lunges at " + n.getName() + " and stumbles.", p);
			return;
		}

		int dmg = p.rollDamage(rng) + p.getLevel();
		n.damage(dmg);
		p.send("{Y}You BASH " + n.getName() + ", knocking it senseless! (" + dmg + "){x}");
		room.broadcast(p.getName() + " bashes " + n.getName() + " with a mighty blow!", p);

		if(!n.isAlive()) {
			killNpc(n, p);
		}
		else {
			n.setStunnedRounds(1);
		}
	}

	public boolean isOnline(Player p) {

		return online.get(key(p.getName())) == p;
	}

	/*---------------------------------------------------------------------
	 * stopCombat(c) - c stops fighting, and nobody in the room fights c
	 *---------------------------------------------------------------------*/
	public void stopCombat(Character c) {

		c.setFighting(null);

		if(c.getRoom() != null) {
			for(Character o : c.getRoom().getOccupants()) {
				if(o.getFighting() == c) {
					o.setFighting(null);
				}
			}
		}
	}

	private static final String[][] HIT_VERBS = {
		{ "scratch", "scratches" },
		{ "hit", "hits" },
		{ "wound", "wounds" },
		{ "maul", "mauls" },
		{ "DEVASTATE", "DEVASTATES" }
	};

	private static String[] hitVerb(int dmg) {

		if(dmg <= 2)  return HIT_VERBS[0];
		if(dmg <= 5)  return HIT_VERBS[1];
		if(dmg <= 9)  return HIT_VERBS[2];
		if(dmg <= 14) return HIT_VERBS[3];
		return HIT_VERBS[4];
	}

	/*---------------------------------------------------------------------
	 * attack(a, d) - One combat round from a against d
	 *---------------------------------------------------------------------*/
	private void attack(Character a, Character d) {

		Room room = a.getRoom();
		String aName = Text.cap(a.getName());

		if(d.getFighting() == null) {
			d.setFighting(a);	//anyone being attacked fights back automatically
		}

		if(rng.nextInt(100) < MISS_CHANCE) {
			a.send("You miss " + d.getName() + ".");
			d.send(aName + " misses you.");
			room.broadcast(aName + " misses " + d.getName() + ".", a, d);
			return;
		}

		if(d instanceof Player && ((Player) d).isResting()) {
			((Player) d).setResting(false);
			d.send("{R}You scramble to your feet!{x}");
		}

		int dmg = a.rollDamage(rng);
		int absorbed = 0;
		if(d instanceof Player) {
			absorbed = Math.min(dmg - 1, ((Player) d).absorb(rng));	//armor never stops a hit completely
			dmg -= absorbed;
		}
		String[] verb = hitVerb(dmg);
		d.damage(dmg);

		a.send("{y}You " + verb[0] + " " + d.getName() + ". (" + dmg + "){x}");
		d.send("{r}" + aName + " " + verb[1] + " you! (" + dmg + (absorbed > 0 ? ", armor absorbs " + absorbed : "") + "){x}");
		room.broadcast(aName + " " + verb[1] + " " + d.getName() + ".", a, d);

		if(!d.isAlive()) {
			if(d instanceof Npc) {
				killNpc((Npc) d, a);
			}
			else if(d instanceof Player) {
				killPlayer((Player) d, a);
			}
		}
	}

	/*---------------------------------------------------------------------
	 * killNpc(npc, killer) - Loot, xp, gold, and schedule respawn
	 *---------------------------------------------------------------------*/
	private void killNpc(Npc n, Character killer) {


		Room room = n.getRoom();
		room.broadcast("{R}" + Text.cap(n.getName()) + " is DEAD!{x}");
		stopCombat(n);

		List<String> dropped = new ArrayList<String>();

		for(Npc.Loot loot : n.getLoot()) {
			if(rng.nextInt(100) < loot.chance()) {
				Item item = itemCatalog.create(loot.itemId());
				room.addRoomItem(item);
				dropped.add(item.getName());
			}
		}
		for(Item item : new ArrayList<Item>(n.getInventory())) {
			n.removeInventoryItem(item);
			room.addRoomItem(item);
			dropped.add(item.getName());
		}
		if(!dropped.isEmpty()) {
			room.broadcast(Text.wrap(Text.cap(n.getName()) + " drops " + Text.joinList(dropped) + "."));
		}

		world.npcDied(n, System.currentTimeMillis());

		if(killer instanceof Player) {
			reward((Player) killer, n, room);
		}
	}

	/*---------------------------------------------------------------------
	 * reward(killer, npc, room) - Gold and experience for a kill. Group
	 * 		members in the room share both (with a bonus for grouping),
	 * 		and all of them get quest credit.
	 *---------------------------------------------------------------------*/
	private void reward(Player killer, Npc n, Room room) {

		List<Player> party = new ArrayList<Player>();
		party.add(killer);

		if(killer.getGroup() != null) {
			for(Player m : killer.getGroup().getMembers()) {
				if(m != killer && m.getRoom() == room && m.isAlive()) {
					party.add(m);
				}
			}
		}
		int size = party.size();

		if(n.getGoldValue() > 0) {
			int gold = n.getGoldValue() / 2 + rng.nextInt(n.getGoldValue() / 2 + 1);
			int share = gold / size;
			for(Player m : party) {
				int mine = m == killer ? gold - share * (size - 1) : share;
				if(mine > 0) {
					m.addGold(mine);
					m.send("{Y}" + (size > 1 ? "Your share of the loot: " + mine + " gold." : "You loot " + mine + " gold.") + "{x}");
				}
			}
		}

		if(n.getXpValue() > 0) {
			int total = n.getXpValue() * (100 + GROUP_BONUS_PERCENT * (size - 1)) / 100;
			int share = (total + size - 1) / size;

			for(Player m : party) {
				m.send(size > 1 ? "You gain " + share + " experience. {w}(group of " + size + "){x}"
								: "You gain " + share + " experience.");
				grantXp(m, share);
			}
		}

		for(Player m : party) {
			creditKill(m, n);
		}
	}

	/*---------------------------------------------------------------------
	 * grantXp(p, amount) - Add experience and announce any level gained
	 *---------------------------------------------------------------------*/
	public void grantXp(Player m, int amount) {

		int levels = m.gainXp(amount);
		if(levels > 0) {
			m.send("{Y}*** You are now level " + m.getLevel() + "! You feel stronger. (max hp " + m.getMaxHp() + ") ***{x}");
			if(m.getRoom() != null) {
				m.getRoom().broadcast(m.getName() + " glows briefly with newfound strength.", m);
			}
			if(m.getGroup() != null) {
				m.getGroup().send("{G}[Group] " + m.getName() + " has reached level " + m.getLevel() + "!{x}", m);
			}
		}
	}

	/*---------------------------------------------------------------------
	 * creditKill(p, npc) - Advance kill quests for this creature
	 *---------------------------------------------------------------------*/
	private void creditKill(Player p, Npc n) {

		for(Map.Entry<String,Integer> e : p.getActiveQuests().entrySet()) {

			Quest q = questCatalog.get(e.getKey());
			if(q == null || !q.isKill() || !q.targetId().equals(n.getTemplateId()) || e.getValue() >= q.count()) {
				continue;
			}
			int now = e.getValue() + 1;
			e.setValue(now);
			p.send("{G}[Quest] " + q.name() + ": " + now + "/" + q.count()
					+ (now >= q.count() ? " - done! Return to " + giverName(q) + "." : "") + "{x}");
		}
	}

	public String giverName(Quest q) {

		Npc proto = npcCatalog.create(q.giverId());
		return proto == null ? "the quest giver" : proto.getName();
	}

	/*---------------------------------------------------------------------
	 * killPlayer(p, killer) - Respawn at the temple, lose 10% gold
	 *---------------------------------------------------------------------*/
	private void killPlayer(Player p, Character killer) {

		Room room = p.getRoom();
		stopCombat(p);
		p.setResting(false);
		p.setFollowing(null);

		p.send("\n{R}*** You have been slain by " + killer.getName() + "! ***{x}\n");
		room.broadcast("{R}" + p.getName() + " has been slain by " + killer.getName() + "!{x}", p);

		int lost = p.getGold() / 10;
		p.addGold(-lost);

		room.removeOccupant(p);
		Room temple = world.getRespawnRoom();
		place(p, temple);
		p.setHp(p.getMaxHp());

		p.send(Text.wrap("Everything goes dark... Then warm light. You awaken upon the altar, whole again."
				+ (lost > 0 ? " Your purse feels lighter (-" + lost + " gold)." : "")) + "\n");
		temple.broadcast(p.getName() + " materializes upon the altar, gasping for breath.", p);
		p.send(temple.describe(p));
	}

	/*=====================================================================
	 * GAME TICK
	 *=====================================================================*/

	private void safeTick() {

		try {
			tick();
		}
		catch(Throwable t) {
			Log.error("Game tick failed", t);
		}
	}

	private void tick() {

		synchronized(lock) {

			tickCount++;
			long now = System.currentTimeMillis();

			//Players swing at their targets
			for(Player p : new ArrayList<Player>(online.values())) {

				Character target = p.getFighting();
				if(target == null) {
					continue;
				}
				if(!validTarget(p, target)) {
					p.setFighting(null);
					continue;
				}
				attack(p, target);
			}

			//NPCs fight back, attack on sight, or wander
			for(Npc n : new ArrayList<Npc>(world.getActiveNpcs())) {

				if(n.getRoom() == null || !n.isAlive()) {
					continue;
				}

				Character target = n.getFighting();
				if(target != null && !validTarget(n, target)) {
					target = findAttacker(n);
					n.setFighting(target);
				}

				if(target != null && n.getStunnedRounds() > 0) {
					n.setStunnedRounds(n.getStunnedRounds() - 1);
					n.getRoom().broadcast(Text.cap(n.getName()) + " is still reeling and can't attack!");
				}
				else if(target != null) {
					attack(n, target);
				}
				else if(n.isAggressive() && !targetsFor(n, now).isEmpty()) {

					List<Player> players = targetsFor(n, now);
					Player victim = players.get(rng.nextInt(players.size()));
					if(victim.isResting()) {
						victim.setResting(false);
					}
					n.setFighting(victim);
					if(victim.getFighting() == null) {
						victim.setFighting(n);
					}
					victim.send("{R}" + Text.cap(n.getName()) + " attacks you!{x}");
					n.getRoom().broadcast(Text.cap(n.getName()) + " attacks " + victim.getName() + "!", victim);
				}
				else if(n.wanders() && rng.nextInt(100) < WANDER_CHANCE) {
					wander(n);
				}
			}

			//Group members jump in to help each other
			autoAssist();

			//Regenerate out of combat; much faster while resting
			if(tickCount % REGEN_EVERY_TICKS == 0) {

				for(Player p : online.values()) {
					if(p.getFighting() == null) {
						int amount = Math.max(1, p.getMaxHp() / 15);
						p.heal(p.isResting() ? amount * REST_MULTIPLIER : amount);
						if(p.isResting() && p.getHp() >= p.getMaxHp()) {
							p.setResting(false);
							p.send("{g}You feel fully rested and climb to your feet.{x}");
						}
					}
				}
				for(Npc n : world.getActiveNpcs()) {
					if(n.getFighting() == null) {
						n.heal(Math.max(1, n.getMaxHp() / 10));
					}
				}
			}

			//Respawn dead NPCs
			for(Npc n : world.respawnDue(now, npcCatalog)) {
				n.getRoom().broadcast(Text.cap(n.getName()) + " arrives.", n);
			}

			if(tickCount % ITEM_RESET_EVERY_TICKS == 0) {
				world.resetItems(itemCatalog);
			}

			flushAll();

			if(tickCount % AUTOSAVE_EVERY_TICKS == 0) {
				for(Player p : online.values()) {
					queueSave(p);
				}
			}
		}
	}

	/*---------------------------------------------------------------------
	 * targetsFor(npc, now) - Players an aggressive NPC may jump: anyone
	 * 		who has been in the room longer than the arrival grace period
	 *---------------------------------------------------------------------*/
	private List<Player> targetsFor(Npc n, long now) {

		List<Player> out = new ArrayList<Player>();
		for(Player p : n.getRoom().getPlayers()) {
			if(now - p.getArrivedAt() >= ARRIVAL_GRACE_MS) {
				out.add(p);
			}
		}
		return out;
	}

	/*---------------------------------------------------------------------
	 * autoAssist() - Idle group members join a fight a groupmate in the
	 * 		same room is having with a monster
	 *---------------------------------------------------------------------*/
	private void autoAssist() {

		for(Player p : online.values()) {

			if(p.getGroup() == null || !p.isAutoAssist() || p.getFighting() != null || p.getRoom() == null) {
				continue;
			}
			for(Player m : p.getGroup().getMembers()) {
				if(m != p && m.getRoom() == p.getRoom() && m.getFighting() instanceof Npc && m.getFighting().isAlive()) {
					Npc target = (Npc) m.getFighting();
					p.send("{y}You leap to " + m.getName() + "'s aid!{x}");
					startCombat(p, target);
					break;
				}
			}
		}
	}

	private boolean validTarget(Character attacker, Character target) {

		return target.isAlive() && target.getRoom() != null && target.getRoom() == attacker.getRoom();
	}

	private Character findAttacker(Npc n) {

		for(Character c : n.getRoom().getOccupants()) {
			if(c.getFighting() == n) {
				return c;
			}
		}
		return null;
	}

	/*---------------------------------------------------------------------
	 * wander(npc) - Random unlocked exit within the NPC's own zone
	 *---------------------------------------------------------------------*/
	private void wander(Npc n) {

		List<Exit> options = new ArrayList<Exit>();

		for(Exit e : n.getRoom().getExits()) {
			Room target = world.getRoom(e.targetRoomId());
			if(!e.isLocked() && target.getZone() == n.getRoom().getZone()) {
				options.add(e);
			}
		}
		if(!options.isEmpty()) {
			moveCharacter(n, options.get(rng.nextInt(options.size())));
		}
	}

	/*=====================================================================
	 * SAVING
	 *=====================================================================*/

	/*---------------------------------------------------------------------
	 * saveLater(p) - Save from a command (caller holds lock)
	 *---------------------------------------------------------------------*/
	public void saveLater(Player p) {

		queueSave(p);
	}

	/*---------------------------------------------------------------------
	 * queueSave(p) - Snapshot the player and queue the database write.
	 * 		Caller MUST hold the lock. Because snapshots are taken and
	 * 		queued under the lock, and the saver is a single thread, writes
	 * 		reach the database in exactly the order the snapshots were taken
	 * 		(an older autosave can never overwrite a newer logout save).
	 * 		The newest snapshot is also kept in memory so a login never
	 * 		uses a stale database row (which allowed item duplication).
	 *---------------------------------------------------------------------*/
	private void queueSave(Player p) {

		PlayerRecord r = toRecord(p);
		snapshots.put(key(r.name()), r);

		try {
			saver.execute(() -> saveNow(r));
		}
		catch(RejectedExecutionException e) {
			saveNow(r);		//only during shutdown, after the saver has stopped
		}
	}

	private void saveNow(PlayerRecord r) {

		try {
			store.save(r);
		}
		catch(StoreException e) {
			Log.error("Could not save " + r.name(), e);
		}
	}

	private PlayerRecord toRecord(Player p) {

		List<String> ids = new ArrayList<String>();
		for(Item item : p.getInventory()) {
			ids.add(item.getId());
		}

		String roomId = p.getRoom() != null ? p.getRoom().getId() : world.getStartRoomId();
		String wielded = p.getWielded() != null ? p.getWielded().getId() : null;

		List<String> worn = new ArrayList<String>();
		for(ArmorItem a : p.getWornItems()) {
			worn.add(a.getId());
		}
		List<QuestState> quests = new ArrayList<QuestState>();
		for(Map.Entry<String,Integer> e : p.getActiveQuests().entrySet()) {
			quests.add(new QuestState(e.getKey(), false, e.getValue()));
		}
		for(String id : p.getDoneQuests()) {
			quests.add(new QuestState(id, true, 0));
		}

		return new PlayerRecord(p.getId(), p.getName(), p.getPasswordHash(), roomId, p.getLevel(), p.getXp(),
				Math.max(1, p.getHp()), p.getMaxHp(), p.getGold(), wielded, ids, p.isColor(), worn, quests);
	}

	private Player fromRecord(PlayerRecord r) {

		Player p = new Player(r.name(), r.maxHp());
		p.setId(r.id());
		p.setPasswordHash(r.passwordHash());
		p.setLevel(r.level());
		p.setXp(r.xp());
		p.setGold(r.gold());
		p.setHp(Math.max(1, r.hp()));
		p.setColor(r.color());

		for(String id : r.itemIds()) {
			Item item = itemCatalog.create(id);
			if(item != null) {
				p.forceAddInventoryItem(item);
			}
			else {
				Log.warn(r.name() + " had unknown item " + id + "; dropping it");
			}
		}

		if(r.wieldedItemId() != null) {
			Item w = p.findItemById(r.wieldedItemId());
			if(w instanceof WeaponItem) {
				p.setWielded((WeaponItem) w);
			}
		}

		for(String id : r.wornItemIds()) {
			for(Item item : p.getInventory()) {
				if(item.getId().equals(id) && item instanceof ArmorItem && !p.isWorn(item)
						&& p.getWorn(((ArmorItem) item).getSlot()) == null) {
					p.wear((ArmorItem) item);
					break;
				}
			}
		}

		for(QuestState q : r.quests()) {
			if(questCatalog.get(q.questId()) == null) {
				continue;	//quest removed from quests.xml
			}
			if(q.done()) {
				p.getDoneQuests().add(q.questId());
			}
			else {
				p.getActiveQuests().put(q.questId(), q.progress());
			}
		}
		return p;
	}

	/*---------------------------------------------------------------------
	 * shutdown() - Tell everyone, save everyone
	 *---------------------------------------------------------------------*/
	public void shutdown() {

		int count;

		synchronized(lock) {
			ticker.shutdownNow();
			count = online.size();
			for(Player p : online.values()) {
				p.send("\n{R}The realm is shutting down. Your progress has been saved.{x}");
				queueSave(p);
			}
			flushAll();
			for(Player p : online.values()) {
				if(p.getConnection() != null) {
					p.getConnection().close();
				}
			}
		}

		//Let every queued save finish (in order) before closing the database
		saver.shutdown();
		try {
			if(!saver.awaitTermination(20, TimeUnit.SECONDS)) {
				Log.warn("Timed out waiting for saves to finish");
			}
		}
		catch(InterruptedException ignored) {
			Thread.currentThread().interrupt();
		}
		store.close();
		Log.info("Shutdown complete; saved " + count + " online players");
	}

	/*=====================================================================
	 * ACCESSORS (for CommandHandler)
	 *=====================================================================*/

	private static String key(String name) {

		return name.toLowerCase(Locale.ROOT);
	}

	public Collection<Player> getOnlinePlayers() {

		return online.values();
	}

	public Player findOnlinePlayer(String query) {

		Player exact = online.get(key(query));
		if(exact != null) {
			return exact;
		}
		for(Player p : online.values()) {
			if(p.matches(query)) {
				return p;
			}
		}
		return null;
	}

	public WorldMap getWorld() { return world; }
	public ItemCatalog getItemCatalog() { return itemCatalog; }
	public QuestCatalog getQuestCatalog() { return questCatalog; }
	public long getTickCount() { return tickCount; }
	public Parser getParser() { return parser; }
	public PlayerStore getStore() { return store; }
	public Random getRandom() { return rng; }
	public LoginLimiter getLoginLimiter() { return loginLimiter; }
}
