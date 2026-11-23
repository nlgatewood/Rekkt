package rekkt.engine.maps;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import rekkt.engine.characters.Character;
import rekkt.engine.characters.Npc;
import rekkt.engine.characters.Player;
import rekkt.engine.items.Item;
import rekkt.engine.util.Text;

/**
 * 
 * @author nlgatewood
 * @Description Instance of a room
 *
 */

public class Room {
	
	public static final List<String> DIRECTIONS = List.of("north", "east", "south", "west", "up", "down");

	private final String id;
	private final Zone zone;
	private final String name;
	private final String description;
	private final String xCoord;
	private final String yCoord;
	private final Map<String,Exit> exits;
	private final List<Item> roomItems;
	private final List<Character> occupants;
	private final List<String> defaultItemIds;
	private final List<Spawn> spawns;

	/*---------------------------------------------------------------------
	 * CONSTRUCTOR
	 *---------------------------------------------------------------------*/
	public Room(String id, Zone zone, String xCoord, String yCoord, String name, String description) {
		
		this.id = id;
		this.zone = zone;
		this.name = name;
		this.description = description;
		this.xCoord = xCoord;
		this.yCoord = yCoord;
		this.exits = new HashMap<String,Exit>();
		this.roomItems = new ArrayList<Item>();
		this.occupants = new ArrayList<Character>();
		this.defaultItemIds = new ArrayList<String>();
		this.spawns = new ArrayList<Spawn>();
	}
	
	/*---------------------------------------------------------------------
	 * describe(viewer) - Full room description as seen by a player
	 *---------------------------------------------------------------------*/
	public String describe(Player viewer) {
		
		StringBuilder sb = new StringBuilder();
		
		sb.append("{C}").append(name).append("{x} {b}[").append(zone.getName()).append("]{x}\n");
		sb.append(Text.wrap(description)).append('\n');
		
		if(!roomItems.isEmpty()) {
			
			List<String> names = new ArrayList<String>();
			for(Item item : roomItems) {
				names.add(item.getName());
			}
			sb.append("{y}").append(Text.wrap("You see " + Text.joinList(Text.groupCounts(names)) + ".")).append("{x}\n");
		}
		
		for(Character c : occupants) {
			
			if(c == viewer) {
				continue;
			}
			
			String fight = "";
			if(c.getFighting() != null) {
				fight = c.getFighting() == viewer ? " {R}(fighting YOU!){x}" : " {r}(fighting " + c.getFighting().getName() + "){x}";
			}
			
			if(c instanceof Npc) {
				sb.append("{m}").append(((Npc) c).getRoomDescription()).append("{x}").append(fight).append('\n');
			}
			else {
				sb.append("{M}").append(c.getName()).append(" is here.{x}").append(fight).append('\n');
			}
		}
		
		List<String> exitNames = new ArrayList<String>();
		for(Exit exit : getExits()) {
			exitNames.add(exit.direction() + (exit.isLocked() ? "(locked)" : ""));
		}
		sb.append("{g}Exits: ").append(exitNames.isEmpty() ? "none" : String.join(" ", exitNames)).append("{x}");
		
		return sb.toString();
	}
	
	/*---------------------------------------------------------------------
	 * broadcast(text, exclude...) - Send to every player in the room
	 *---------------------------------------------------------------------*/
	public void broadcast(String text, Character... exclude) {
		
		outer:
		for(Character c : occupants) {
			for(Character ex : exclude) {
				if(c == ex) {
					continue outer;
				}
			}
			c.send(text);
		}
	}
	
	/*---------------------------------------------------------------------
	 * Exits
	 *---------------------------------------------------------------------*/
	public void addExit(Exit exit) {
		
		exits.put(exit.direction(), exit);
	}
	
	public Exit getExit(String direction) {
		
		return exits.get(direction);
	}
	
	/*---------------------------------------------------------------------
	 * getExitRoom(String direction) - Target room id, or null
	 *---------------------------------------------------------------------*/
	public String getExitRoom(String direction) {
		
		Exit e = exits.get(direction);
		return e == null ? null : e.targetRoomId();
	}
	
	/** Exits in compass order (north, east, south, west, up, down). */
	public List<Exit> getExits() {
		
		List<Exit> out = new ArrayList<Exit>();
		for(String dir : DIRECTIONS) {
			if(exits.containsKey(dir)) {
				out.add(exits.get(dir));
			}
		}
		return out;
	}

	/*---------------------------------------------------------------------
	 * Items
	 *---------------------------------------------------------------------*/
	public void addRoomItem(Item item) {
		
		roomItems.add(item);
	}
	
	public Item findRoomItem(String query) {
		
		for(Item item : roomItems) {
			if(item.matches(query)) {
				return item;
			}
		}
		return null;
	}
	
	public boolean removeRoomItem(Item item) {
		
		return roomItems.remove(item);
	}
	
	public List<Item> getRoomItems() {
		
		return Collections.unmodifiableList(roomItems);
	}
	
	public int countItemsWithId(String itemId) {
		
		int n = 0;
		for(Item item : roomItems) {
			if(item.getId().equals(itemId)) {
				n++;
			}
		}
		return n;
	}
	
	/*---------------------------------------------------------------------
	 * Occupants (players and NPCs)
	 *---------------------------------------------------------------------*/
	public void addOccupant(Character c) {
		
		if(!occupants.contains(c)) {
			occupants.add(c);
		}
	}
	
	public void removeOccupant(Character c) {
		
		occupants.remove(c);
	}
	
	public List<Character> getOccupants() {
		
		return Collections.unmodifiableList(occupants);
	}
	
	/*---------------------------------------------------------------------
	 * findOccupant(query, exclude) - Find a player or NPC by name
	 *---------------------------------------------------------------------*/
	public Character findOccupant(String query, Character exclude) {
		
		for(Character c : occupants) {
			if(c != exclude && c.matches(query)) {
				return c;
			}
		}
		return null;
	}
	
	public List<Player> getPlayers() {
		
		List<Player> out = new ArrayList<Player>();
		for(Character c : occupants) {
			if(c instanceof Player) {
				out.add((Player) c);
			}
		}
		return out;
	}
	
	public List<Npc> getNpcs() {
		
		List<Npc> out = new ArrayList<Npc>();
		for(Character c : occupants) {
			if(c instanceof Npc) {
				out.add((Npc) c);
			}
		}
		return out;
	}
	
	/*---------------------------------------------------------------------
	 * Defaults (what the room starts with / resets to)
	 *---------------------------------------------------------------------*/
	public List<String> getDefaultItemIds() {
		
		return defaultItemIds;
	}
	
	public List<Spawn> getSpawns() {
		
		return spawns;
	}
	
	/*---------------------------------------------------------------------
	 * Getters
	 *---------------------------------------------------------------------*/
	public String getId() {
		
		return id;
	}
	
	public Zone getZone() {
		
		return zone;
	}
	
	public String getName() {
		
		return name;
	}

	public String getDescription() {
		
		return description;
	}
	
	public String getXCoord() {
		
		return xCoord;
	}
	
	public String getYCoord() {
		
		return yCoord;
	}
}
