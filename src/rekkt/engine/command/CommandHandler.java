package rekkt.engine.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import rekkt.engine.GameEngine;
import rekkt.engine.characters.Character;
import rekkt.engine.characters.Group;
import rekkt.engine.characters.Npc;
import rekkt.engine.characters.Player;
import rekkt.engine.items.ArmorItem;
import rekkt.engine.items.ConsumableItem;
import rekkt.engine.items.ContainerItem;
import rekkt.engine.items.Item;
import rekkt.engine.items.KeyItem;
import rekkt.engine.items.WeaponItem;
import rekkt.engine.maps.Exit;
import rekkt.engine.maps.MapRenderer;
import rekkt.engine.maps.Room;
import rekkt.engine.quests.Quest;
import rekkt.engine.util.Ansi;
import rekkt.engine.util.Text;

/**
 *
 * @author nlgatewood
 * @Description Executes player commands. Called with the engine lock held.
 *
 */

public class CommandHandler {

	private static final Set<String> FILLER = Set.of("a", "an", "the", "at", "to", "from", "room", "my");
	private static final int FLEE_FAIL_CHANCE = 35;
	private static final long BASH_COOLDOWN_MS = 12_000;
	private static final long BANDAGE_COOLDOWN_MS = 45_000;
	private static final int MAX_FOLLOW_CHAIN = 8;

	//Commands you can use without getting up from a rest
	private static final Set<String> RESTFUL = Set.of("look", "inventory", "score", "say", "tell", "emote", "shout",
			"who", "help", "quest", "map", "group", "gtell", "equipment", "consider", "save", "color", "rest",
			"eat", "drink", "use", "bandage", "talk", "list", "quit", "stand");

	private final GameEngine engine;

	/*---------------------------------------------------------------------
	 * CONSTRUCTOR
	 *---------------------------------------------------------------------*/
	public CommandHandler(GameEngine engine) {

		this.engine = engine;
	}

	/*---------------------------------------------------------------------
	 * handle(player, command) - process the entered command. Returns false
	 * 		if the player wants to quit.
	 *---------------------------------------------------------------------*/
	public boolean handle(Player p, Command command) {

		String commandWord = command.getCommandWord();

		//ensure command is valid
		if(!command.getIsValid()) {
			p.send("'" + Ansi.escape(commandWord) + "' command not recognized. Type {W}help{x} for a list of commands.");
			return true;
		}

		if(p.isResting() && !RESTFUL.contains(commandWord)) {
			p.setResting(false);
			p.send("You stop resting and get to your feet.");
		}

		switch(commandWord) {
			case "north": case "south": case "east": case "west": case "up": case "down":
				moveCmd(p, commandWord);
				break;
			case "go":         goCmd(p, command); break;
			case "look":       lookCmd(p, command); break;
			case "inventory":  inventoryCmd(p); break;
			case "take":       takeCmd(p, command); break;
			case "drop":       dropCmd(p, command); break;
			case "give":       giveCmd(p, command); break;
			case "wield":      wieldCmd(p, command); break;
			case "unwield":    unwieldCmd(p); break;
			case "use":        useCmd(p, command, null); break;
			case "eat":        useCmd(p, command, "eat"); break;
			case "drink":      useCmd(p, command, "drink"); break;
			case "say":        sayCmd(p, command); break;
			case "tell":       tellCmd(p, command); break;
			case "emote":      emoteCmd(p, command); break;
			case "shout":      shoutCmd(p, command); break;
			case "who":        whoCmd(p); break;
			case "score":      scoreCmd(p); break;
			case "talk":       talkCmd(p, command); break;
			case "list":       listCmd(p); break;
			case "buy":        buyCmd(p, command); break;
			case "sell":       sellCmd(p, command); break;
			case "kill":       killCmd(p, command); break;
			case "flee":       fleeCmd(p); break;
			case "save":       saveCmd(p); break;
			case "color":      colorCmd(p); break;
			case "help":       helpCmd(p); break;
			case "follow":     followCmd(p, command); break;
			case "group":      groupCmd(p, command); break;
			case "gtell":      gtellCmd(p, command); break;
			case "assist":     assistCmd(p, command); break;
			case "consider":   considerCmd(p, command); break;
			case "bash":       bashCmd(p); break;
			case "bandage":    bandageCmd(p); break;
			case "wear":       wearCmd(p, command); break;
			case "remove":     removeCmd(p, command); break;
			case "equipment":  equipmentCmd(p); break;
			case "quest":      questCmd(p, command); break;
			case "rest":       restCmd(p); break;
			case "stand":      standCmd(p); break;
			case "map":        mapCmd(p); break;
			case "quit":
				if(p.getFighting() != null) {
					p.send("You can't quit in the middle of a fight! Try {W}flee{x} first.");
					return true;
				}
				p.send("Farewell, " + p.getName() + ". May your blade stay sharp.");
				return false;
			default:
				p.send("You're not sure how to '" + commandWord + "'.");
		}
		return true;
	}

	/*---------------------------------------------------------------------
	 * target(command) - The words after the command, minus filler words
	 * 		like "the" and the legacy "room" ("take room knife")
	 *---------------------------------------------------------------------*/
	private static List<String> words(Command command) {

		List<String> out = new ArrayList<String>();
		for(String w : command.getNextCommandWords()) {
			if(!FILLER.contains(w)) {
				out.add(w);
			}
		}
		return out;
	}

	private static String target(Command command) {

		return String.join(" ", words(command));
	}

	/*=====================================================================
	 * MOVEMENT
	 *=====================================================================*/

	/*---------------------------------------------------------------------
	 * goCmd() - "go north", "go n"
	 *---------------------------------------------------------------------*/
	private void goCmd(Player p, Command command) {

		String word = command.getNextCommandWord(0);

		if(word == null) {
			p.send("Go where?");
			return;
		}

		String dir = engine.getParser().getValidator().getCommandAlias(word);

		if(!Room.DIRECTIONS.contains(dir)) {
			p.send("'" + Ansi.escape(word) + "' isn't a direction. Try north, south, east, west, up or down.");
			return;
		}
		moveCmd(p, dir);
	}

	/*---------------------------------------------------------------------
	 * moveCmd() - Move to the room in the given direction
	 *---------------------------------------------------------------------*/
	private void moveCmd(Player p, String direction) {

		if(p.getFighting() != null) {
			p.send("You are fighting for your life! Try {W}flee{x}.");
			return;
		}

		Exit exit = p.getRoom().getExit(direction);

		if(exit == null) {
			p.send("You can't go " + direction + " from here.");
			return;
		}

		if(exit.isLocked()) {

			Item key = p.findItemById(exit.keyId());

			if(key == null) {
				p.send("The way " + direction + " is locked. Perhaps there is a key somewhere.");
				return;
			}
			p.send("{c}You unlock the way " + direction + " with " + key.getName() + " and pass through.{x}");
		}

		List<Player> followers = followersOf(p);
		Room room = engine.moveCharacter(p, exit);
		p.send(room.describe(p));
		warnDanger(p, room);

		for(Player f : followers) {
			followThrough(f, p, exit, 1);
		}
	}

	/*---------------------------------------------------------------------
	 * followersOf(leader) - Players in the leader's room following them
	 *---------------------------------------------------------------------*/
	private static List<Player> followersOf(Player leader) {

		List<Player> out = new ArrayList<Player>();
		for(Player other : leader.getRoom().getPlayers()) {
			if(other != leader && other.getFollowing() == leader) {
				out.add(other);
			}
		}
		return out;
	}

	/*---------------------------------------------------------------------
	 * followThrough(f, leader, exit, depth) - A follower trails the
	 * 		leader through the same exit (and their own followers trail
	 * 		them). A locked door the leader opened stays open for them.
	 *---------------------------------------------------------------------*/
	private void followThrough(Player f, Player leader, Exit exit, int depth) {

		if(depth > MAX_FOLLOW_CHAIN) {
			return;
		}
		if(f.getFighting() != null) {
			f.send("{R}" + leader.getName() + " leaves " + exit.direction() + ", but you're too busy fighting to follow!{x}");
			return;
		}
		if(f.isResting()) {
			f.setResting(false);
			f.send("You scramble to your feet.");
		}

		List<Player> followers = followersOf(f);
		f.send("You follow " + leader.getName() + " " + exit.direction() + ".");
		Room room = engine.moveCharacter(f, exit);
		f.send(room.describe(f));
		warnDanger(f, room);

		for(Player next : followers) {
			followThrough(next, f, exit, depth + 1);
		}
	}

	/*---------------------------------------------------------------------
	 * warnDanger(p, room) - Arriving next to monsters that attack on sight
	 *---------------------------------------------------------------------*/
	private void warnDanger(Player p, Room room) {

		List<String> threats = new ArrayList<String>();
		for(Npc n : room.getNpcs()) {
			if(n.isAggressive() && n.getFighting() == null) {
				threats.add(n.getName());
			}
		}
		if(!threats.isEmpty()) {
			p.send("{R}" + Text.wrap("Danger! " + Text.cap(Text.joinList(Text.groupCounts(threats)))
					+ (threats.size() == 1 ? " notices you and readies to attack!" : " notice you and ready to attack!")) + "{x}");
		}
	}

	/*---------------------------------------------------------------------
	 * fleeCmd() - Escape combat. You retreat the way you came if that's
	 * 		safe, otherwise toward a room with no monsters waiting.
	 *---------------------------------------------------------------------*/
	private void fleeCmd(Player p) {

		if(p.getFighting() == null) {
			p.send("You aren't fighting anyone.");
			return;
		}

		List<Exit> options = new ArrayList<Exit>();
		for(Exit e : p.getRoom().getExits()) {
			if(!e.isLocked() || p.findItemById(e.keyId()) != null) {
				options.add(e);
			}
		}

		if(options.isEmpty()) {
			p.send("There's nowhere to run!");
			return;
		}
		if(engine.getRandom().nextInt(100) < FLEE_FAIL_CHANCE) {
			p.send("{y}You try to flee, but can't break away!{x}");
			p.getRoom().broadcast(p.getName() + " tries to flee, but fails!", p);
			return;
		}

		List<Exit> safe = new ArrayList<Exit>();
		Exit back = null;

		for(Exit e : options) {
			if(isSafe(engine.getWorld().getRoom(e.targetRoomId()))) {
				safe.add(e);
			}
			if(e.direction().equals(p.getBackDirection())) {
				back = e;
			}
		}

		Exit exit;
		if(back != null && safe.contains(back)) {
			exit = back;
		}
		else if(!safe.isEmpty()) {
			exit = safe.get(engine.getRandom().nextInt(safe.size()));
		}
		else if(back != null) {
			exit = back;
		}
		else {
			exit = options.get(engine.getRandom().nextInt(options.size()));
		}

		engine.stopCombat(p);
		p.send(exit == back ? "{y}You flee back the way you came, " + exit.direction() + "!{x}"
							: "{y}You flee " + exit.direction() + " in a panic!{x}");
		p.getRoom().broadcast(p.getName() + " panics and flees!", p);

		Room room = engine.moveCharacter(p, exit);
		p.send(room.describe(p));
		warnDanger(p, room);
	}

	private static boolean isSafe(Room room) {

		for(Npc n : room.getNpcs()) {
			if(n.isAggressive()) {
				return false;
			}
		}
		return true;
	}

	/*=====================================================================
	 * LOOKING
	 *=====================================================================*/

	/*---------------------------------------------------------------------
	 * lookCmd() - Look at the room, an item, or a character.
	 * 		Also handles 'inspect room', 'inspect inventory', 'read sign'.
	 *---------------------------------------------------------------------*/
	private void lookCmd(Player p, Command command) {

		String what = target(command);
		Room room = p.getRoom();

		if(what.isEmpty()) {
			p.send(room.describe(p));
			return;
		}
		if(what.equals("inventory") || what.equals("inv")) {
			inventoryCmd(p);
			return;
		}
		if(what.equals("me") || what.equals("self")) {
			scoreCmd(p);
			return;
		}

		Item item = room.findRoomItem(what);
		if(item == null) {
			item = p.findInventoryItem(what);
		}
		if(item != null) {
			p.send("{y}" + Text.cap(item.getName()) + "{x}");
			p.send(Text.wrap(item.getDescription()));
			if(item.getDetails() != null) {
				p.send("{w}" + item.getDetails() + "{x}");
			}
			return;
		}

		Character c = room.findOccupant(what, null);

		if(c instanceof Npc) {
			Npc n = (Npc) c;
			p.send("{m}" + Text.cap(n.getName()) + "{x}");
			p.send(Text.wrap(n.getDescription()));
			p.send(Text.cap(n.getName()) + " " + n.healthDescription() + ".");
			if(n.isShopkeeper()) {
				p.send("{w}(" + Text.cap(n.getName()) + " has goods for sale. Type {W}list{w}.){x}");
			}
			if(n.isHostile()) {
				p.send(considerLine(p, n));
			}
			questHint(p, n);
			return;
		}
		if(c instanceof Player) {
			Player other = (Player) c;
			if(other == p) {
				scoreCmd(p);
				return;
			}
			p.send("{M}" + other.getName() + "{x} is a level " + other.getLevel() + " adventurer.");
			p.send(other.getName() + " " + other.healthDescription() + ".");
			p.send(other.getWielded() != null ? other.getName() + " is wielding " + other.getWielded().getName() + "."
											  : other.getName() + " is unarmed.");
			if(!other.getWornItems().isEmpty()) {
				List<String> gear = new ArrayList<String>();
				for(ArmorItem a : other.getWornItems()) {
					gear.add(a.getName());
				}
				p.send(Text.wrap(other.getName() + " is wearing " + Text.joinList(gear) + "."));
			}
			other.send(p.getName() + " looks you over.");
			return;
		}

		p.send("You don't see '" + Ansi.escape(what) + "' here.");
	}

	/*---------------------------------------------------------------------
	 * inventoryCmd() - List what the player is carrying
	 *---------------------------------------------------------------------*/
	private void inventoryCmd(Player p) {

		List<String> items = new ArrayList<String>();
		List<String> bags = new ArrayList<String>();

		for(Item item : p.getInventory()) {
			if(item instanceof ContainerItem) {
				bags.add(item.getName() + " (+" + ((ContainerItem) item).getContainerSize() + ")");
			}
			else {
				items.add(item.getName() + (item == p.getWielded() ? " {g}(wielded){x}" : p.isWorn(item) ? " {g}(worn){x}" : ""));
			}
		}

		p.send("{C}You are carrying (" + p.getItemCount() + "/" + p.getCapacity() + "):{x}");

		if(items.isEmpty()) {
			p.send("  nothing at all");
		}
		for(String line : Text.groupCounts(items)) {
			p.send("  " + line);
		}
		if(!bags.isEmpty()) {
			p.send("{C}Bags:{x} " + Text.joinList(bags));
		}
		p.send("{Y}Gold:{x} " + p.getGold());
	}

	/*---------------------------------------------------------------------
	 * scoreCmd() - Character sheet
	 *---------------------------------------------------------------------*/
	private void scoreCmd(Player p) {

		p.send("{C}" + p.getName() + "{x}, level " + p.getLevel() + " adventurer");
		p.send("  Health: " + p.getHp() + "/" + p.getMaxHp() + "    Gold: " + p.getGold());
		p.send("  Experience: " + p.getXp() + " (next level at " + p.getXpToNextLevel() + ")");
		p.send("  Wielding: " + (p.getWielded() != null ? p.getWielded().getName() + " (damage 1-" + p.getWielded().getDamage() + ")" : "nothing (fists, damage 1-2)"));
		p.send("  Armor: " + p.getArmor() + (p.getWornItems().isEmpty() ? " (wearing nothing protective)" : " (type {W}eq{x} to see your gear)"));
		if(p.getGroup() != null) {
			p.send("  Group: " + p.getGroup().size() + " members, led by " + p.getGroup().getLeader().getName());
		}
		if(p.getFollowing() != null) {
			p.send("  Following: " + p.getFollowing().getName());
		}
		p.send("  Quests: " + p.getActiveQuests().size() + " active, " + p.getDoneQuests().size() + " completed");
		p.send("  Carrying: " + p.getItemCount() + "/" + p.getCapacity() + " items, " + p.getBagCount() + "/" + Player.MAX_BAGS + " bags");
		p.send("  Location: " + p.getRoom().getName() + " (" + p.getRoom().getZone().getName() + ")");
	}

	/*=====================================================================
	 * ITEMS
	 *=====================================================================*/

	/*---------------------------------------------------------------------
	 * takeCmd() - Take item(s) from the room
	 *---------------------------------------------------------------------*/
	private void takeCmd(Player p, Command command) {

		String what = target(command);
		Room room = p.getRoom();

		if(what.isEmpty()) {
			p.send("Take what?");
			return;
		}

		if(what.equals("all")) {

			List<String> taken = new ArrayList<String>();
			boolean full = false;

			for(Item item : new ArrayList<Item>(room.getRoomItems())) {
				if(item.isFixed()) {
					continue;
				}
				if(!p.addInventoryItem(item)) {
					full = true;
					continue;
				}
				room.removeRoomItem(item);
				taken.add(item.getName());
			}

			if(taken.isEmpty()) {
				p.send(full ? "You can't carry any more." : "There's nothing here you can take.");
				return;
			}
			p.send(Text.wrap("You take " + Text.joinList(Text.groupCounts(taken)) + "."));
			room.broadcast(Text.wrap(p.getName() + " takes " + Text.joinList(Text.groupCounts(taken)) + "."), p);
			if(full) {
				p.send("You can't carry any more.");
			}
			return;
		}

		Item item = room.findRoomItem(what);

		if(item == null) {
			p.send("Can't find a '" + Ansi.escape(what) + "' to take.");
			return;
		}
		if(item.isFixed()) {
			p.send("You can't take " + item.getName() + ".");
			return;
		}
		if(!p.addInventoryItem(item)) {
			p.send(item instanceof ContainerItem ? "You can't carry more than " + Player.MAX_BAGS + " bags."
												 : "Your hands are full. Drop something or find a bag.");
			return;
		}

		room.removeRoomItem(item);
		p.send("You take " + item.getName() + ".");
		room.broadcast(p.getName() + " takes " + item.getName() + ".", p);
	}

	/*---------------------------------------------------------------------
	 * dropCmd() - Drop item(s) from your inventory into the current room
	 *---------------------------------------------------------------------*/
	private void dropCmd(Player p, Command command) {

		String what = target(command);
		Room room = p.getRoom();

		if(what.isEmpty()) {
			p.send("Drop what?");
			return;
		}

		if(what.equals("all")) {

			List<String> dropped = new ArrayList<String>();

			for(Item item : new ArrayList<Item>(p.getInventory())) {
				if(!(item instanceof ContainerItem)) {
					p.removeInventoryItem(item);
					room.addRoomItem(item);
					dropped.add(item.getName());
				}
			}
			if(dropped.isEmpty()) {
				p.send("You have nothing to drop.");
				return;
			}
			p.send(Text.wrap("You drop " + Text.joinList(Text.groupCounts(dropped)) + "."));
			room.broadcast(Text.wrap(p.getName() + " drops " + Text.joinList(Text.groupCounts(dropped)) + "."), p);
			return;
		}

		Item item = p.findInventoryItem(what);

		if(item == null) {
			p.send("You don't have a '" + Ansi.escape(what) + "'.");
			return;
		}
		if(!p.canRemove(item)) {
			p.send("You'd have nowhere to put your things. Drop some items first.");
			return;
		}

		p.removeInventoryItem(item);
		room.addRoomItem(item);
		p.send("You drop " + item.getName() + ".");
		room.broadcast(p.getName() + " drops " + item.getName() + ".", p);
	}

	/*---------------------------------------------------------------------
	 * giveCmd() - "give potion to bob", "give potion bob"
	 *---------------------------------------------------------------------*/
	private void giveCmd(Player p, Command command) {

		List<String> w = words(command);

		if(w.size() < 2) {
			p.send("Give what to whom?  (give <item> <person>)");
			return;
		}

		String who = w.get(w.size() - 1);
		String what = String.join(" ", w.subList(0, w.size() - 1));

		Item item = p.findInventoryItem(what);
		if(item == null) {
			p.send("You don't have a '" + Ansi.escape(what) + "'.");
			return;
		}

		Character target = p.getRoom().findOccupant(who, p);
		if(target == null) {
			p.send("You don't see '" + Ansi.escape(who) + "' here.");
			return;
		}
		if(!p.canRemove(item)) {
			p.send("You'd have nowhere to put your things. Give away some items first.");
			return;
		}
		if(!target.canCarry(item)) {
			p.send(Text.cap(target.getName()) + " can't carry any more.");
			return;
		}

		p.removeInventoryItem(item);
		target.addInventoryItem(item);

		p.send("You give " + item.getName() + " to " + target.getName() + ".");
		target.send("{c}" + p.getName() + " gives you " + item.getName() + ".{x}");
		p.getRoom().broadcast(p.getName() + " gives " + item.getName() + " to " + target.getName() + ".", p, target);

		if(target instanceof Npc) {
			p.send(Text.cap(target.getName()) + " accepts it with a nod.");
		}
	}

	/*---------------------------------------------------------------------
	 * wieldCmd() / unwieldCmd()
	 *---------------------------------------------------------------------*/
	private void wieldCmd(Player p, Command command) {

		String what = target(command);

		if(what.isEmpty()) {
			p.send(p.getWielded() == null ? "Wield what?" : "You are wielding " + p.getWielded().getName() + ".");
			return;
		}

		Item item = p.findInventoryItem(what);

		if(item == null) {
			p.send("You don't have a '" + Ansi.escape(what) + "'.");
			return;
		}
		if(item instanceof ArmorItem) {
			wear(p, (ArmorItem) item);
			return;
		}
		if(!(item instanceof WeaponItem)) {
			p.send(Text.cap(item.getName()) + " isn't much of a weapon.");
			return;
		}

		p.setWielded((WeaponItem) item);
		p.send("You wield " + item.getName() + ".");
		p.getRoom().broadcast(p.getName() + " wields " + item.getName() + ".", p);
	}

	private void unwieldCmd(Player p) {

		if(p.getWielded() == null) {
			p.send("You aren't wielding anything.");
			return;
		}
		p.send("You lower " + p.getWielded().getName() + ".");
		p.setWielded(null);
	}

	/*---------------------------------------------------------------------
	 * useCmd() - use / eat / drink an item
	 *---------------------------------------------------------------------*/
	private void useCmd(Player p, Command command, String verb) {

		String what = target(command);
		String v = verb == null ? "use" : verb;

		if(what.isEmpty()) {
			p.send(Text.cap(v) + " what?");
			return;
		}

		Item item = p.findInventoryItem(what);

		if(item == null) {
			Item inRoom = p.getRoom().findRoomItem(what);
			p.send(inRoom != null ? "You'll need to pick up " + inRoom.getName() + " first."
								  : "You don't have a '" + Ansi.escape(what) + "'.");
			return;
		}

		if(item instanceof ConsumableItem) {

			ConsumableItem food = (ConsumableItem) item;

			if(verb != null && !verb.equals(food.getVerb())) {
				p.send("You can't " + verb + " " + item.getName() + ". Try '" + food.getVerb() + "'.");
				return;
			}

			p.removeInventoryItem(item);
			int healed = p.heal(food.getHealAmount());
			p.send("You " + food.getVerb() + " " + item.getName() + "." + (healed > 0 ? " {g}You feel better. (+" + healed + " hp){x}" : ""));
			p.getRoom().broadcast(p.getName() + " " + food.getVerb() + "s " + item.getName() + ".", p);
			return;
		}
		if(verb != null) {
			p.send("You can't " + verb + " " + item.getName() + "!");
			return;
		}
		if(item instanceof KeyItem) {
			p.send("Keys work on their own. Just walk through a locked passage while carrying it.");
			return;
		}
		if(item instanceof WeaponItem) {
			p.send("Try {W}wield " + what + "{x}.");
			return;
		}
		if(item.getId().equals("M003")) {
			p.send("You walk the dog with " + item.getName() + ". Nailed it.");
			p.getRoom().broadcast(p.getName() + " does an impressive yo-yo trick.", p);
			return;
		}
		p.send("You can't figure out how to use " + item.getName() + ".");
	}

	/*=====================================================================
	 * COMMUNICATION
	 *=====================================================================*/

	private static String said(Command command) {

		return Ansi.escape(command.getRawArgs());
	}

	private void sayCmd(Player p, Command command) {

		String msg = said(command);

		if(msg.isEmpty()) {
			p.send("Say what?");
			return;
		}
		p.send("{c}You say, '" + msg + "'{x}");
		p.getRoom().broadcast("{c}" + p.getName() + " says, '" + msg + "'{x}", p);
	}

	private void tellCmd(Player p, Command command) {

		String[] parts = command.getRawArgs().split("\\s+", 2);

		if(parts.length < 2 || parts[1].isBlank()) {
			p.send("Tell whom what?  (tell <name> <message>)");
			return;
		}

		Player target = engine.findOnlinePlayer(parts[0]);

		if(target == null) {
			p.send("No adventurer named '" + Ansi.escape(parts[0]) + "' is in the realm.");
			return;
		}
		if(target == p) {
			p.send("You mutter to yourself.");
			return;
		}

		String msg = Ansi.escape(parts[1].strip());
		p.send("{G}You tell " + target.getName() + ", '" + msg + "'{x}");
		target.send("{G}" + p.getName() + " tells you, '" + msg + "'{x}");
	}

	private void emoteCmd(Player p, Command command) {

		String msg = said(command);

		if(msg.isEmpty()) {
			p.send("Emote what?  (e.g. emote waves happily)");
			return;
		}
		p.getRoom().broadcast(p.getName() + " " + msg);
	}

	private void shoutCmd(Player p, Command command) {

		String msg = said(command);

		if(msg.isEmpty()) {
			p.send("Shout what?");
			return;
		}
		p.send("{Y}You shout, '" + msg + "'{x}");
		for(Player other : engine.getOnlinePlayers()) {
			if(other != p) {
				other.send("{Y}" + p.getName() + " shouts, '" + msg + "'{x}");
			}
		}
	}

	private void whoCmd(Player p) {

		p.send("{C}Adventurers in the realm:{x}");

		for(Player other : engine.getOnlinePlayers()) {
			p.send(String.format("  [Lv %2d] %-16s %s", other.getLevel(), other.getName(), other.getRoom().getZone().getName()));
		}
		int n = engine.getOnlinePlayers().size();
		p.send(n + (n == 1 ? " adventurer" : " adventurers") + " online.");
	}

	/*---------------------------------------------------------------------
	 * talkCmd() - Talk to an NPC
	 *---------------------------------------------------------------------*/
	private void talkCmd(Player p, Command command) {

		String who = target(command);

		if(who.isEmpty()) {
			p.send("Talk to whom?");
			return;
		}

		Character c = p.getRoom().findOccupant(who, p);

		if(c == null) {
			p.send("You don't see '" + Ansi.escape(who) + "' here.");
			return;
		}
		if(c instanceof Player) {
			p.send("To talk with other adventurers use {W}say <message>{x} or {W}tell " + c.getName() + " <message>{x}.");
			return;
		}

		Npc n = (Npc) c;
		String line = n.nextDialogue();
		String name = Text.cap(n.getName());

		if(line == null) {
			p.send(n.isHostile() ? name + " snarls at you. It's not interested in conversation." : name + " has nothing to say.");
			return;
		}

		//Lines beginning with '*' are actions:  "*wags its tail."
		if(line.startsWith("*")) {
			p.send("{m}" + Text.wrap(name + " " + line.substring(1)) + "{x}");
		}
		else {
			p.send("{m}" + Text.wrap(name + " says, '" + line + "'") + "{x}");
		}
		p.getRoom().broadcast(p.getName() + " chats with " + n.getName() + ".", p);
		questHint(p, n);
	}

	/*=====================================================================
	 * SHOPS
	 *=====================================================================*/

	private Npc shopkeeper(Player p) {

		for(Npc n : p.getRoom().getNpcs()) {
			if(n.isShopkeeper()) {
				return n;
			}
		}
		p.send("There's nobody here selling anything.");
		return null;
	}

	private void listCmd(Player p) {

		Npc shop = shopkeeper(p);
		if(shop == null) {
			return;
		}

		p.send("{C}" + Text.cap(shop.getName()) + " has for sale:{x}");

		for(String id : shop.getShopItems()) {
			Item item = engine.getItemCatalog().peek(id);
			String detail = item.getDetails() == null ? "" : item.getDetails();
			p.send(String.format("  {Y}%4d gold{x}  %-28s {w}%s{x}", item.getValue(), item.getName(), detail));
		}
		p.send("You have " + p.getGold() + " gold. Type {W}buy <item>{x}, or {W}sell <item>{x} for half its value.");
	}

	private void buyCmd(Player p, Command command) {

		String what = target(command);
		Npc shop = shopkeeper(p);

		if(shop == null) {
			return;
		}
		if(what.isEmpty()) {
			p.send("Buy what? Type {W}list{x} to see what's for sale.");
			return;
		}

		for(String id : shop.getShopItems()) {

			Item proto = engine.getItemCatalog().peek(id);

			if(!proto.matches(what)) {
				continue;
			}
			if(p.getGold() < proto.getValue()) {
				p.send(Text.cap(shop.getName()) + " shakes their head. 'That's " + proto.getValue() + " gold, and you've only got " + p.getGold() + ".'");
				return;
			}

			Item item = engine.getItemCatalog().create(id);

			if(!p.addInventoryItem(item)) {
				p.send("You can't carry any more.");
				return;
			}
			p.addGold(-proto.getValue());
			p.send("You buy " + item.getName() + " for " + proto.getValue() + " gold.");
			p.getRoom().broadcast(p.getName() + " buys " + item.getName() + ".", p);
			return;
		}
		p.send(Text.cap(shop.getName()) + " doesn't sell that. Type {W}list{x} to see what's for sale.");
	}

	private void sellCmd(Player p, Command command) {

		String what = target(command);
		Npc shop = shopkeeper(p);

		if(shop == null) {
			return;
		}

		Item item = p.findInventoryItem(what);

		if(item == null) {
			p.send("You don't have a '" + Ansi.escape(what) + "'.");
			return;
		}
		if(item.getValue() <= 0) {
			p.send(Text.cap(shop.getName()) + " isn't interested in " + item.getName() + ".");
			return;
		}
		if(!p.canRemove(item)) {
			p.send("You'd have nowhere to put your things. Sell some items first.");
			return;
		}

		int price = Math.max(1, item.getValue() / 2);
		p.removeInventoryItem(item);
		p.addGold(price);
		p.send("You sell " + item.getName() + " for " + price + " gold.");
		p.getRoom().broadcast(p.getName() + " sells " + item.getName() + ".", p);
	}

	/*=====================================================================
	 * COMBAT
	 *=====================================================================*/

	private void killCmd(Player p, Command command) {

		String who = target(command);

		if(who.isEmpty()) {
			p.send("Attack whom?");
			return;
		}
		if(p.getFighting() != null) {
			p.send("You're already fighting " + p.getFighting().getName() + "!");
			return;
		}

		Character c = p.getRoom().findOccupant(who, p);

		if(c == null) {
			p.send("You don't see '" + Ansi.escape(who) + "' here.");
			return;
		}
		if(c instanceof Player) {
			p.send("You can't bring yourself to attack a fellow adventurer." + (((Player) c).getFighting() != null
					? " Did you mean {W}assist " + c.getName() + "{x}?" : ""));
			return;
		}

		Npc n = (Npc) c;

		if(!n.isHostile()) {
			p.send(Text.cap(n.getName()) + " is not someone you want to pick a fight with.");
			return;
		}
		engine.startCombat(p, n);
	}

	/*=====================================================================
	 * PLAYING TOGETHER: follow, group, gtell, assist
	 *=====================================================================*/

	/*---------------------------------------------------------------------
	 * followCmd() - "follow bob" trails Bob wherever he walks.
	 * 		"follow" / "follow self" / "unfollow" stops.
	 *---------------------------------------------------------------------*/
	private void followCmd(Player p, Command command) {

		String who = target(command);

		if(who.isEmpty() || who.equals("self") || who.equals("me") || who.equals("stop") || who.equals("none")) {
			if(p.getFollowing() == null) {
				p.send("You aren't following anyone. Type {W}follow <name>{x} to follow another adventurer.");
				return;
			}
			Player was = p.getFollowing();
			p.setFollowing(null);
			p.send("You stop following " + was.getName() + ".");
			was.send(p.getName() + " stops following you.");
			return;
		}

		Character c = p.getRoom().findOccupant(who, p);

		if(!(c instanceof Player)) {
			p.send(c == null ? "You don't see '" + Ansi.escape(who) + "' here." : "You can only follow other adventurers.");
			return;
		}

		Player leader = (Player) c;

		//No loops: walk the leader's chain and make sure it doesn't come back to us
		for(Player x = leader; x != null; x = x.getFollowing()) {
			if(x == p) {
				p.send(leader.getName() + " is already following you. Somebody has to lead!");
				return;
			}
		}

		p.setFollowing(leader);
		p.send("{c}You now follow " + leader.getName() + ". Type {W}follow self{c} to stop.{x}");
		leader.send("{c}" + p.getName() + " starts following you.{x}");
	}

	/*---------------------------------------------------------------------
	 * groupCmd() - group / group invite <name> / group accept / group
	 * 		decline / group leave / group kick <name> / group autoassist
	 *---------------------------------------------------------------------*/
	private void groupCmd(Player p, Command command) {

		List<String> w = words(command);
		String sub = w.isEmpty() ? "" : w.get(0);
		String arg = w.size() > 1 ? String.join(" ", w.subList(1, w.size())) : "";

		switch(sub) {
			case "":
			case "list":
			case "show":
				groupShow(p);
				return;
			case "invite":
			case "add":
				groupInvite(p, arg);
				return;
			case "accept":
			case "join":
			case "yes":
				groupAccept(p);
				return;
			case "decline":
			case "no":
				if(p.getPendingInviter() == null) {
					p.send("Nobody has invited you to a group.");
					return;
				}
				p.getPendingInviter().send("{G}[Group] " + p.getName() + " declines your invitation.{x}");
				p.send("You decline " + p.getPendingInviter().getName() + "'s invitation.");
				p.setPendingInviter(null);
				return;
			case "leave":
			case "quit":
			case "disband":
				if(p.getGroup() == null) {
					p.send("You aren't in a group.");
					return;
				}
				p.send("You leave the group.");
				engine.leaveGroup(p, p.getName() + " has left the group.");
				return;
			case "kick":
			case "remove":
				groupKick(p, arg);
				return;
			case "autoassist":
			case "assist":
				p.setAutoAssist(!p.isAutoAssist());
				p.send("Auto-assist is now " + (p.isAutoAssist() ? "{G}ON{x}: you'll jump into your group's fights automatically."
															   : "OFF: use {W}assist{x} to join a groupmate's fight."));
				return;
			default:
				groupInvite(p, String.join(" ", w));	//"group bob" = invite bob
		}
	}

	private void groupShow(Player p) {

		Group g = p.getGroup();

		if(g == null) {
			p.send("You aren't in a group. Type {W}group invite <name>{x} to start one.");
			if(p.getPendingInviter() != null) {
				p.send("{G}" + p.getPendingInviter().getName() + " has invited you to a group. Type {W}group accept{G}.{x}");
			}
			return;
		}

		p.send("{C}Your group:{x}");
		for(Player m : g.getMembers()) {
			String where = m.getRoom() == p.getRoom() ? "{g}here{x}" : m.getRoom().getName();
			String state = m.getFighting() != null ? " {R}fighting " + m.getFighting().getName() + "{x}"
					: m.isResting() ? " {c}resting{x}" : "";
			p.send(String.format("  %s [Lv %2d] %-16s %3d/%-3d hp  %s%s",
					g.isLeader(m) ? "{Y}*{x}" : " ", m.getLevel(), m.getName(), m.getHp(), m.getMaxHp(), where, state));
		}
		p.send("{w}Kills share experience and gold among members in the same room, with a "
				+ "bonus for every extra member. Auto-assist: " + (p.isAutoAssist() ? "on" : "off") + ".{x}");
	}

	private void groupInvite(Player p, String who) {

		if(who.isEmpty()) {
			p.send("Invite whom?  (group invite <name>)");
			return;
		}

		Player target = engine.findOnlinePlayer(who);

		if(target == null) {
			p.send("No adventurer named '" + Ansi.escape(who) + "' is in the realm.");
			return;
		}
		if(target == p) {
			p.send("You're already on your own side.");
			return;
		}
		if(p.getGroup() != null && !p.getGroup().isLeader(p)) {
			p.send("Only the group leader, " + p.getGroup().getLeader().getName() + ", can invite people.");
			return;
		}
		if(p.getGroup() != null && p.getGroup().isFull()) {
			p.send("Your group is full (" + Group.MAX_SIZE + " members).");
			return;
		}
		if(target.getGroup() != null) {
			p.send(target.getName() + (target.getGroup() == p.getGroup() ? " is already in your group." : " is already in a group."));
			return;
		}

		target.setPendingInviter(p);
		p.send("{G}You invite " + target.getName() + " to join your group.{x}");
		target.send("{G}" + p.getName() + " invites you to join their group. Type {W}group accept{G} or {W}group decline{G}.{x}");
	}

	private void groupAccept(Player p) {

		Player inviter = p.getPendingInviter();
		p.setPendingInviter(null);

		if(inviter == null || !engine.isOnline(inviter)) {
			p.send("Nobody has invited you to a group.");
			return;
		}
		if(p.getGroup() != null) {
			p.send("You're already in a group. Type {W}group leave{x} first.");
			return;
		}

		Group g = inviter.getGroup();
		if(g != null && !g.isLeader(inviter)) {
			p.send(inviter.getName() + " is no longer leading a group.");
			return;
		}
		if(g != null && g.isFull()) {
			p.send(inviter.getName() + "'s group is full.");
			return;
		}
		if(g == null) {
			g = new Group(inviter);
		}

		g.send("{G}[Group] " + p.getName() + " joins the group!{x}", null);
		g.add(p);
		p.send("{G}You join " + g.getLeader().getName() + "'s group. Type {W}gtell <msg>{G} to talk to your group.{x}");

		Player leader = g.getLeader();
		if(leader.getRoom() == p.getRoom() && p.getFollowing() == null && leader.getFollowing() != p) {
			p.setFollowing(leader);
			p.send("{c}You now follow " + leader.getName() + ". Type {W}follow self{c} to wander on your own.{x}");
		}
	}

	private void groupKick(Player p, String who) {

		Group g = p.getGroup();

		if(g == null || !g.isLeader(p)) {
			p.send("Only a group leader can remove members.");
			return;
		}
		for(Player m : g.getMembers()) {
			if(m != p && m.matches(who)) {
				m.send("{G}[Group] You have been removed from the group.{x}");
				if(m.getFollowing() == p) {
					m.setFollowing(null);
				}
				engine.leaveGroup(m, m.getName() + " has been removed from the group.");
				return;
			}
		}
		p.send("There's nobody named '" + Ansi.escape(who) + "' in your group.");
	}

	private void gtellCmd(Player p, Command command) {

		String msg = said(command);

		if(p.getGroup() == null) {
			p.send("You aren't in a group.");
			return;
		}
		if(msg.isEmpty()) {
			p.send("Tell your group what?");
			return;
		}
		p.send("{G}[Group] You: " + msg + "{x}");
		p.getGroup().send("{G}[Group] " + p.getName() + ": " + msg + "{x}", p);
	}

	/*---------------------------------------------------------------------
	 * assistCmd() - "assist bob" joins Bob's fight. With no name, helps
	 * 		whichever groupmate here is fighting.
	 *---------------------------------------------------------------------*/
	private void assistCmd(Player p, Command command) {

		String who = target(command);

		if(p.getFighting() != null) {
			p.send("You're already fighting " + p.getFighting().getName() + "!");
			return;
		}

		Player friend = null;

		if(who.isEmpty()) {
			if(p.getGroup() != null) {
				for(Player m : p.getGroup().getMembers()) {
					if(m != p && m.getRoom() == p.getRoom() && m.getFighting() instanceof Npc) {
						friend = m;
						break;
					}
				}
			}
			if(friend == null) {
				p.send("Assist whom?  (assist <name>)");
				return;
			}
		}
		else {
			Character c = p.getRoom().findOccupant(who, p);
			if(!(c instanceof Player)) {
				p.send(c == null ? "You don't see '" + Ansi.escape(who) + "' here." : "You can only assist other adventurers. Try {W}kill{x}.");
				return;
			}
			friend = (Player) c;
		}

		if(!(friend.getFighting() instanceof Npc)) {
			p.send(friend.getName() + " isn't fighting anything.");
			return;
		}

		p.send("{y}You rush to help " + friend.getName() + "!{x}");
		engine.startCombat(p, (Npc) friend.getFighting());
	}

	/*=====================================================================
	 * COMBAT EXTRAS: consider, bash, bandage
	 *=====================================================================*/

	private void considerCmd(Player p, Command command) {

		String who = target(command);

		if(who.isEmpty()) {
			p.send("Consider whom?  (consider <creature>)");
			return;
		}

		Character c = p.getRoom().findOccupant(who, p);

		if(c == null) {
			p.send("You don't see '" + Ansi.escape(who) + "' here.");
			return;
		}
		if(c instanceof Player) {
			p.send(c.getName() + " is a fellow adventurer, level " + ((Player) c).getLevel() + ".");
			return;
		}

		Npc n = (Npc) c;
		if(!n.isHostile()) {
			p.send(Text.cap(n.getName()) + " isn't looking for a fight.");
			return;
		}
		p.send(considerLine(p, n));
		if(n.isAggressive()) {
			p.send("{r}" + Text.cap(n.getName()) + " attacks on sight.{x}");
		}
	}

	/*---------------------------------------------------------------------
	 * considerLine(p, npc) - Compare how fast each of you would win
	 *---------------------------------------------------------------------*/
	private String considerLine(Player p, Npc n) {

		double hit = 0.85;
		int weapon = p.getWielded() != null ? p.getWielded().getDamage() : 2;
		double yourDamage = hit * ((weapon + 1) / 2.0 + p.getLevel() / 2);
		double theirDamage = hit * Math.max(1.0, (n.getMaxDamage() + 1) / 2.0 - p.getArmor() / 2.0);

		double roundsToWin = n.getHp() / yourDamage;
		double roundsToLose = p.getHp() / theirDamage;
		double ratio = roundsToLose / roundsToWin;
		String name = Text.cap(n.getName());

		if(ratio >= 4)   return "{G}You could beat " + n.getName() + " with your eyes closed.{x}";
		if(ratio >= 2)   return "{g}" + name + " should be an easy fight.{x}";
		if(ratio >= 1.3) return "{y}A fair fight, but the odds are in your favour.{x}";
		if(ratio >= 0.9) return "{Y}" + name + " is an even match. Have a potion ready.{x}";
		if(ratio >= 0.5) return "{r}" + name + " would probably kill you. Bring friends.{x}";
		return "{R}Death would be quick. Very quick.{x}";
	}

	private void bashCmd(Player p) {

		if(!(p.getFighting() instanceof Npc)) {
			p.send("You need to be fighting something to bash it.");
			return;
		}
		long now = System.currentTimeMillis();
		if(now < p.getBashReadyAt()) {
			p.send("You're still recovering from your last bash. (" + secondsLeft(p.getBashReadyAt(), now) + "s)");
			return;
		}
		p.setBashReadyAt(now + BASH_COOLDOWN_MS);
		engine.bash(p, (Npc) p.getFighting());
	}

	private void bandageCmd(Player p) {

		long now = System.currentTimeMillis();

		if(p.getHp() >= p.getMaxHp()) {
			p.send("You aren't hurt.");
			return;
		}
		if(now < p.getBandageReadyAt()) {
			p.send("You've used up your clean bandages for now. (" + secondsLeft(p.getBandageReadyAt(), now) + "s)");
			return;
		}
		p.setBandageReadyAt(now + BANDAGE_COOLDOWN_MS);
		int healed = p.heal(5 + 2 * p.getLevel());
		p.send("{g}You bind your wounds with a strip of cloth. (+" + healed + " hp){x}");
		p.getRoom().broadcast(p.getName() + " quickly bandages their wounds.", p);
	}

	private static long secondsLeft(long readyAt, long now) {

		return (readyAt - now + 999) / 1000;
	}

	/*=====================================================================
	 * EQUIPMENT: wear, remove, equipment
	 *=====================================================================*/

	private void wearCmd(Player p, Command command) {

		String what = target(command);

		if(what.isEmpty()) {
			p.send("Wear what?");
			return;
		}

		Item item = p.findInventoryItem(what);

		if(item == null) {
			p.send("You don't have a '" + Ansi.escape(what) + "'.");
			return;
		}
		if(item instanceof WeaponItem) {
			p.setWielded((WeaponItem) item);
			p.send("You wield " + item.getName() + ".");
			p.getRoom().broadcast(p.getName() + " wields " + item.getName() + ".", p);
			return;
		}
		if(!(item instanceof ArmorItem)) {
			p.send("You can't wear " + item.getName() + ".");
			return;
		}
		wear(p, (ArmorItem) item);
	}

	private void wear(Player p, ArmorItem item) {

		if(p.isWorn(item)) {
			p.send("You're already wearing " + item.getName() + ".");
			return;
		}
		ArmorItem old = p.wear(item);
		if(old != null) {
			p.send("You take off " + old.getName() + ".");
		}
		p.send("You put on " + item.getName() + ". {w}(armor " + p.getArmor() + "){x}");
		p.getRoom().broadcast(p.getName() + " puts on " + item.getName() + ".", p);
	}

	private void removeCmd(Player p, Command command) {

		String what = target(command);

		if(what.isEmpty()) {
			p.send("Remove what?  (remove <item>, or {W}eq{x} to see what you're wearing)");
			return;
		}
		for(ArmorItem a : new ArrayList<ArmorItem>(p.getWornItems())) {
			if(a.matches(what)) {
				p.takeOff(a.getSlot());
				p.send("You take off " + a.getName() + ".");
				p.getRoom().broadcast(p.getName() + " takes off " + a.getName() + ".", p);
				return;
			}
		}
		if(p.getWielded() != null && p.getWielded().matches(what)) {
			unwieldCmd(p);
			return;
		}
		p.send("You aren't wearing a '" + Ansi.escape(what) + "'.");
	}

	private void equipmentCmd(Player p) {

		p.send("{C}You are using:{x}");
		p.send(String.format("  %-8s %s", "weapon", p.getWielded() != null
				? p.getWielded().getName() + " {w}" + p.getWielded().getDetails() + "{x}" : "{w}(fists, damage 1-2){x}"));

		for(String slot : ArmorItem.SLOTS) {
			ArmorItem a = p.getWorn(slot);
			p.send(String.format("  %-8s %s", slot, a != null ? a.getName() + " {w}" + a.getDetails() + "{x}" : "{w}(nothing){x}"));
		}
		p.send("Total armor: " + p.getArmor() + ". Each hit you take is reduced by up to that much.");
	}

	/*=====================================================================
	 * QUESTS
	 *=====================================================================*/

	/*---------------------------------------------------------------------
	 * questCmd() - quest / quest accept <#|name> / quest complete /
	 * 		quest abandon <#|name>
	 *---------------------------------------------------------------------*/
	private void questCmd(Player p, Command command) {

		List<String> w = words(command);
		String sub = w.isEmpty() ? "" : w.get(0);
		String arg = w.size() > 1 ? String.join(" ", w.subList(1, w.size())) : "";

		switch(sub) {
			case "":
			case "list":
			case "log":
				questList(p);
				return;
			case "accept":
			case "take":
			case "start":
				questAccept(p, arg);
				return;
			case "complete":
			case "finish":
			case "turnin":
			case "hand":
			case "done":
				questComplete(p);
				return;
			case "abandon":
			case "drop":
				questAbandon(p, arg);
				return;
			default:
				p.send("Try {W}quest{x}, {W}quest accept <number>{x}, {W}quest complete{x} or {W}quest abandon <name>{x}.");
		}
	}

	private void questList(Player p) {

		if(p.getActiveQuests().isEmpty()) {
			p.send("{C}Your quest journal is empty.{x}");
		}
		else {
			p.send("{C}Your quests:{x}");
			for(String id : p.getActiveQuests().keySet()) {
				Quest q = engine.getQuestCatalog().get(id);
				int have = progress(p, q);
				p.send("  " + (have >= q.count() ? "{G}[done]{x} " : "") + "{W}" + q.name() + "{x} " + have + "/" + q.count()
						+ "  {w}" + q.summary() + (have >= q.count() ? " Return to " + engine.giverName(q) + "." : "") + "{x}");
			}
		}

		List<Quest> offered = offeredHere(p);
		List<String> locked = new ArrayList<String>();

		for(Npc n : p.getRoom().getNpcs()) {
			for(Quest q : engine.getQuestCatalog().offeredBy(n.getTemplateId())) {
				if(isEligibleExceptLevel(p, q) && p.getLevel() < q.minLevel()) {
					locked.add(q.name() + " (level " + q.minLevel() + ")");
				}
			}
		}

		if(!offered.isEmpty()) {
			p.send("{C}Offered here:{x}");
			for(int i = 0; i < offered.size(); i++) {
				Quest q = offered.get(i);
				p.send("  " + (i + 1) + ". {W}" + q.name() + "{x} from " + engine.giverName(q) + "  {w}" + q.summary()
						+ " Reward: " + rewardText(q) + "{x}");
			}
			p.send("Type {W}quest accept <number>{x} to take one on.");
		}
		if(!locked.isEmpty()) {
			p.send("{w}" + Text.wrap("Not yet: " + Text.joinList(locked) + ".") + "{x}");
		}
		if(hasCompletableHere(p)) {
			p.send("{G}You can hand in a quest here. Type {W}quest complete{G}.{x}");
		}
		if(p.getActiveQuests().isEmpty() && offered.isEmpty()) {
			p.send("{w}Talk to the townsfolk of Thornwick; several of them need a hand.{x}");
		}
	}

	private void questAccept(Player p, String which) {

		List<Quest> offered = offeredHere(p);

		if(offered.isEmpty()) {
			p.send("Nobody here has a task for you right now.");
			return;
		}

		Quest q = pick(offered, which);
		if(q == null) {
			p.send(which.isEmpty() ? "Accept which quest? Type {W}quest{x} to see what's offered."
								   : "No quest '" + Ansi.escape(which) + "' is offered here.");
			return;
		}

		p.getActiveQuests().put(q.id(), 0);
		String giver = Text.cap(engine.giverName(q));
		p.send("{m}" + Text.wrap(giver + " says, '" + q.offerText() + "'") + "{x}");
		p.send("{G}[Quest accepted] " + q.name() + ": " + q.summary() + "{x}");
		p.getRoom().broadcast(p.getName() + " speaks quietly with " + engine.giverName(q) + ".", p);
	}

	private void questComplete(Player p) {

		boolean any = false;

		for(String id : new ArrayList<String>(p.getActiveQuests().keySet())) {

			Quest q = engine.getQuestCatalog().get(id);
			if(!giverHere(p, q)) {
				continue;
			}
			if(progress(p, q) < q.count()) {
				continue;
			}

			any = true;

			if(q.isCollect()) {
				for(int i = 0; i < q.count(); i++) {
					p.removeInventoryItem(p.findItemById(q.targetId()));
				}
			}
			p.getActiveQuests().remove(id);
			p.getDoneQuests().add(id);

			String giver = Text.cap(engine.giverName(q));
			p.send("{m}" + Text.wrap(giver + " says, '" + q.doneText() + "'") + "{x}");
			p.send("{G}[Quest complete] " + q.name() + "!{x}");
			p.getRoom().broadcast(p.getName() + " has completed a task for " + engine.giverName(q) + ".", p);

			if(q.rewardGold() > 0) {
				p.addGold(q.rewardGold());
				p.send("{Y}You receive " + q.rewardGold() + " gold.{x}");
			}
			if(q.rewardItemId() != null) {
				Item item = engine.getItemCatalog().create(q.rewardItemId());
				if(p.addInventoryItem(item)) {
					p.send("{Y}You receive " + item.getName() + ".{x}");
				}
				else {
					p.getRoom().addRoomItem(item);
					p.send("{Y}You receive " + item.getName() + ", but your hands are full. It's on the ground.{x}");
				}
			}
			if(q.rewardXp() > 0) {
				p.send("You gain " + q.rewardXp() + " experience.");
				engine.grantXp(p, q.rewardXp());
			}
		}

		if(!any) {
			boolean someoneHere = false;
			for(String id : p.getActiveQuests().keySet()) {
				someoneHere |= giverHere(p, engine.getQuestCatalog().get(id));
			}
			p.send(someoneHere ? "You haven't finished that task yet. Type {W}quest{x} to check your progress."
							   : "There's nobody here to hand a quest in to.");
		}
	}

	private void questAbandon(Player p, String which) {

		List<Quest> active = new ArrayList<Quest>();
		for(String id : p.getActiveQuests().keySet()) {
			active.add(engine.getQuestCatalog().get(id));
		}

		Quest q = pick(active, which);
		if(q == null) {
			p.send("Abandon which quest? Use its name or its number in your journal.");
			return;
		}
		p.getActiveQuests().remove(q.id());
		p.send("You abandon '" + q.name() + "'. You can take it up again from " + engine.giverName(q) + ".");
	}

	/** Pick by 1-based number or by (part of) the name. */
	private static Quest pick(List<Quest> quests, String which) {

		if(which.isEmpty()) {
			return quests.size() == 1 ? quests.get(0) : null;
		}
		try {
			int i = Integer.parseInt(which);
			return i >= 1 && i <= quests.size() ? quests.get(i - 1) : null;
		}
		catch(NumberFormatException ignored) {
		}
		for(Quest q : quests) {
			if(q.name().toLowerCase(java.util.Locale.ROOT).contains(which)) {
				return q;
			}
		}
		return null;
	}

	private int progress(Player p, Quest q) {

		if(q.isCollect()) {
			return Math.min(q.count(), p.countItemsWithId(q.targetId()));
		}
		return Math.min(q.count(), p.getActiveQuests().getOrDefault(q.id(), 0));
	}

	private boolean isEligibleExceptLevel(Player p, Quest q) {

		return !p.getActiveQuests().containsKey(q.id()) && !p.getDoneQuests().contains(q.id())
				&& (q.requiresId() == null || p.getDoneQuests().contains(q.requiresId()));
	}

	private List<Quest> offeredHere(Player p) {

		List<Quest> out = new ArrayList<Quest>();
		for(Npc n : p.getRoom().getNpcs()) {
			for(Quest q : engine.getQuestCatalog().offeredBy(n.getTemplateId())) {
				if(isEligibleExceptLevel(p, q) && p.getLevel() >= q.minLevel() && !out.contains(q)) {
					out.add(q);
				}
			}
		}
		return out;
	}

	private static boolean giverHere(Player p, Quest q) {

		for(Npc n : p.getRoom().getNpcs()) {
			if(n.getTemplateId().equals(q.giverId())) {
				return true;
			}
		}
		return false;
	}

	private boolean hasCompletableHere(Player p) {

		for(String id : p.getActiveQuests().keySet()) {
			Quest q = engine.getQuestCatalog().get(id);
			if(giverHere(p, q) && progress(p, q) >= q.count()) {
				return true;
			}
		}
		return false;
	}

	private String rewardText(Quest q) {

		List<String> parts = new ArrayList<String>();
		if(q.rewardXp() > 0) parts.add(q.rewardXp() + " xp");
		if(q.rewardGold() > 0) parts.add(q.rewardGold() + " gold");
		if(q.rewardItemId() != null) parts.add(engine.getItemCatalog().peek(q.rewardItemId()).getName());
		return String.join(", ", parts);
	}

	/*---------------------------------------------------------------------
	 * questHint(p, npc) - After talking to / looking at a quest giver
	 *---------------------------------------------------------------------*/
	private void questHint(Player p, Npc n) {

		for(String id : p.getActiveQuests().keySet()) {
			Quest q = engine.getQuestCatalog().get(id);
			if(q.giverId().equals(n.getTemplateId()) && progress(p, q) >= q.count()) {
				p.send("{G}(You've finished '" + q.name() + "'. Type {W}quest complete{G} to hand it in.){x}");
				return;
			}
		}
		for(Quest q : engine.getQuestCatalog().offeredBy(n.getTemplateId())) {
			if(isEligibleExceptLevel(p, q) && p.getLevel() >= q.minLevel()) {
				p.send("{G}(" + Text.cap(n.getName()) + " has a task for you. Type {W}quest{G} to hear it.){x}");
				return;
			}
		}
	}

	/*=====================================================================
	 * REST AND MAP
	 *=====================================================================*/

	private void restCmd(Player p) {

		if(p.getFighting() != null) {
			p.send("Rest? In the middle of a fight?!");
			return;
		}
		if(p.isResting()) {
			p.send("You're already resting.");
			return;
		}
		if(p.getHp() >= p.getMaxHp()) {
			p.send("You feel fine. No need to rest.");
			return;
		}
		p.setResting(true);
		p.send("{c}You sit down and rest. Your wounds will heal much faster. (Type {W}stand{c} to get up.){x}");
		p.getRoom().broadcast(p.getName() + " sits down to rest.", p);
	}

	private void standCmd(Player p) {

		if(!p.isResting()) {
			p.send("You're already on your feet.");
			return;
		}
		p.setResting(false);
		p.send("You get to your feet.");
		p.getRoom().broadcast(p.getName() + " stands up.", p);
	}

	private void mapCmd(Player p) {

		p.send("{C}" + p.getRoom().getName() + "{x} {b}[" + p.getRoom().getZone().getName() + "]{x}");
		for(String line : MapRenderer.render(p, engine.getWorld(), true)) {
			p.send("  " + line);
		}
		p.send(MapRenderer.legend(true));
	}

	/*=====================================================================
	 * SYSTEM
	 *=====================================================================*/

	private void saveCmd(Player p) {

		engine.saveLater(p);
		p.send("Your progress has been saved. (It's also saved automatically.)");
	}

	private void colorCmd(Player p) {

		p.setColor(!p.isColor());
		p.send("Color is now " + (p.isColor() ? "{G}ON{x}" : "OFF") + ".");
	}

	/*---------------------------------------------------------------------
	 * helpCmd() - Process the 'help' command. Display Help screen
	 *---------------------------------------------------------------------*/
	private void helpCmd(Player p) {

		p.send("{C}Movement{x}\n"
			+ "  n, s, e, w, u, d         Move north/south/east/west/up/down (or 'go north')\n"
			+ "  map                      A map of the rooms around you\n"
			+ "  flee                     Escape a fight (back the way you came, if it's safe)\n"
			+ "{C}Looking around{x}\n"
			+ "  look (l)                 Look at the room\n"
			+ "  look <thing|person>      Examine an item, creature or player (also: inspect, x)\n"
			+ "  inventory (i)            See what you are carrying\n"
			+ "  score                    Your character sheet\n"
			+ "{C}Items and gear{x}\n"
			+ "  take <item> / take all   Pick things up (also: get)\n"
			+ "  drop <item> / drop all   Put things down\n"
			+ "  give <item> <person>     Hand something to someone\n"
			+ "  wield <weapon>           Ready a weapon\n"
			+ "  wear <armor>             Put on a helm, body armor or shield\n"
			+ "  remove <item>            Take off armor or put away your weapon\n"
			+ "  equipment (eq)           What you're wearing and wielding\n"
			+ "  eat / drink / use <item> Eat food, drink potions, use things\n"
			+ "{C}Shops{x}\n"
			+ "  list, buy <item>, sell <item>\n"
			+ "{C}Quests{x}\n"
			+ "  quest                    Your quest journal, and quests offered here\n"
			+ "  quest accept <number>    Take on a quest\n"
			+ "  quest complete           Hand in a finished quest to whoever gave it\n"
			+ "  quest abandon <name>     Give up on a quest\n"
			+ "{C}People{x}\n"
			+ "  talk <npc>               Chat with a townsperson\n"
			+ "  say <msg>   ('<msg>)     Speak to everyone in the room\n"
			+ "  tell <name> <msg>        Private message to any player\n"
			+ "  shout <msg>              Message everyone in the realm\n"
			+ "  emote <action> (:<act>)  e.g. ':waves'  ->  'Bob waves'\n"
			+ "  who                      List players online\n"
			+ "{C}Playing together{x}\n"
			+ "  follow <name>            Walk wherever they walk ('follow self' to stop)\n"
			+ "  group invite <name>      Form a group: kills share xp and gold, with a bonus\n"
			+ "  group accept / leave     Join a group you were invited to / leave it\n"
			+ "  group                    See your group (also: group kick, group autoassist)\n"
			+ "  gtell <msg> (gt)         Talk to your group\n"
			+ "  assist <name>            Join a friend's fight\n"
			+ "{C}Combat{x}\n"
			+ "  consider <creature>      How tough is it?  (con)\n"
			+ "  kill <creature> (k)      Attack! Combat continues every few seconds.\n"
			+ "  bash                     Heavy blow that can stun your foe (12s cooldown)\n"
			+ "  bandage                  Patch yourself up, even mid-fight (45s cooldown)\n"
			+ "  rest / stand             Sit down to heal much faster, and get back up\n"
			+ "{C}Other{x}\n"
			+ "  save, color, help, quit");
	}
}
