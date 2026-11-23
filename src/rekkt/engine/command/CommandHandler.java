package rekkt.engine.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import rekkt.engine.GameEngine;
import rekkt.engine.characters.Character;
import rekkt.engine.characters.Npc;
import rekkt.engine.characters.Player;
import rekkt.engine.items.ConsumableItem;
import rekkt.engine.items.ContainerItem;
import rekkt.engine.items.Item;
import rekkt.engine.items.KeyItem;
import rekkt.engine.items.WeaponItem;
import rekkt.engine.maps.Exit;
import rekkt.engine.maps.Room;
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

		Room room = engine.moveCharacter(p, exit);
		p.send(room.describe(p));
	}

	/*---------------------------------------------------------------------
	 * fleeCmd() - Escape combat through a random exit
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

		Exit exit = options.get(engine.getRandom().nextInt(options.size()));
		engine.stopCombat(p);
		p.send("{y}You flee " + exit.direction() + " in a panic!{x}");
		p.getRoom().broadcast(p.getName() + " panics and flees!", p);

		Room room = engine.moveCharacter(p, exit);
		p.send(room.describe(p));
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
				items.add(item.getName() + (item == p.getWielded() ? " {g}(wielded){x}" : ""));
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
			p.send("You can't bring yourself to attack a fellow adventurer.");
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
			+ "  flee                     Escape from a fight through a random exit\n"
			+ "{C}Looking around{x}\n"
			+ "  look (l)                 Look at the room\n"
			+ "  look <thing|person>      Examine an item, creature or player (also: inspect, x)\n"
			+ "  inventory (i)            See what you are carrying\n"
			+ "  score                    Your character sheet\n"
			+ "{C}Items{x}\n"
			+ "  take <item> / take all   Pick things up (also: get)\n"
			+ "  drop <item> / drop all   Put things down\n"
			+ "  give <item> <person>     Hand something to someone\n"
			+ "  wield <weapon>           Ready a weapon (unwield to put it away)\n"
			+ "  eat / drink / use <item> Eat food, drink potions, use things\n"
			+ "{C}Shops{x}\n"
			+ "  list, buy <item>, sell <item>\n"
			+ "{C}People{x}\n"
			+ "  talk <npc>               Chat with a townsperson\n"
			+ "  say <msg>   ('<msg>)     Speak to everyone in the room\n"
			+ "  tell <name> <msg>        Private message to any player\n"
			+ "  shout <msg>              Message everyone in the realm\n"
			+ "  emote <action> (:<act>)  e.g. ':waves'  ->  'Bob waves'\n"
			+ "  who                      List players online\n"
			+ "{C}Combat{x}\n"
			+ "  kill <creature> (k)      Attack! Combat continues every few seconds.\n"
			+ "{C}Other{x}\n"
			+ "  save, color, help, quit");
	}
}
