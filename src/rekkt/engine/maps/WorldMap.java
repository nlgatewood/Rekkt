package rekkt.engine.maps;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.w3c.dom.Element;

import rekkt.engine.characters.Npc;
import rekkt.engine.characters.NpcCatalog;
import rekkt.engine.items.Item;
import rekkt.engine.items.ItemCatalog;
import rekkt.engine.util.Log;
import rekkt.engine.util.XmlUtil;

/**
 * 
 * @author nlgatewood
 * @Description The whole world: every zone listed in world.xml, an index of
 * 				all rooms, and the NPCs currently alive.
 *
 */

public class WorldMap {
	
	private final Map<String,Zone> map;
	private final Map<String,Room> rooms;
	private final List<Npc> activeNpcs;
	private final String worldName;
	private final String startRoomId;
	private final String respawnRoomId;
	
	/*---------------------------------------------------------------------
	 * CONSTRUCTOR
	 *---------------------------------------------------------------------*/
	public WorldMap() {
		
		map = new LinkedHashMap<String,Zone>();
		rooms = new HashMap<String,Room>();
		activeNpcs = new ArrayList<Npc>();
		
		Element root = XmlUtil.load("/rekkt/lib/maps/world.xml");
		worldName = XmlUtil.text(root, "name", "Rekkt");
		startRoomId = XmlUtil.text(root, "startroom", null);
		respawnRoomId = XmlUtil.text(root, "respawnroom", startRoomId);
		
		createWorld(root);
	}
	
	/*---------------------------------------------------------------------
	 * createWorld() - Load each zone and index its rooms
	 *---------------------------------------------------------------------*/
	private void createWorld(Element root) {
		
		for(Element zoneEl : XmlUtil.children(XmlUtil.child(root, "zones"), "zone")) {
			
			Zone zone = new Zone(zoneEl.getTextContent().strip());
			map.put(zone.getId(), zone);
			
			for(Room room : zone.getRooms()) {
				if(rooms.put(room.getId(), room) != null) {
					throw new IllegalStateException("Room id " + room.getId() + " used in more than one zone");
				}
			}
		}
		
		if(rooms.get(startRoomId) == null || rooms.get(respawnRoomId) == null) {
			throw new IllegalStateException("world.xml start/respawn room does not exist");
		}
		
		//Validate exits so typos in XML show up at startup
		for(Room room : rooms.values()) {
			for(Exit exit : room.getExits()) {
				if(!rooms.containsKey(exit.targetRoomId())) {
					throw new IllegalStateException("Room " + room.getId() + " exit " + exit.direction() + " leads to unknown room " + exit.targetRoomId());
				}
			}
		}
	}
	
	/*---------------------------------------------------------------------
	 * populate() - Place starting items and NPCs
	 *---------------------------------------------------------------------*/
	public void populate(ItemCatalog items, NpcCatalog npcs) {
		
		for(Room room : rooms.values()) {
			
			for(String itemId : room.getDefaultItemIds()) {
				
				Item item = items.create(itemId);
				if(item == null) {
					throw new IllegalStateException("Room " + room.getId() + " references unknown item " + itemId);
				}
				room.addRoomItem(item);
			}
			
			for(Spawn spawn : room.getSpawns()) {
				if(spawnNpc(spawn, npcs) == null) {
					throw new IllegalStateException("Room " + room.getId() + " references unknown npc " + spawn.getNpcId());
				}
			}
		}
		Log.info("World '" + worldName + "' loaded: " + map.size() + " zones, " + rooms.size() + " rooms, " + activeNpcs.size() + " NPCs");
	}
	
	/*---------------------------------------------------------------------
	 * spawnNpc(spawn) - Create the spawn's NPC in its home room
	 *---------------------------------------------------------------------*/
	public Npc spawnNpc(Spawn spawn, NpcCatalog npcs) {
		
		Npc npc = npcs.create(spawn.getNpcId());
		
		if(npc != null) {
			npc.setSpawn(spawn);
			spawn.setCurrent(npc);
			spawn.getHome().addOccupant(npc);
			npc.setRoom(spawn.getHome());
			activeNpcs.add(npc);
		}
		return npc;
	}
	
	/*---------------------------------------------------------------------
	 * npcDied(npc) - Remove from the world and start its respawn timer
	 *---------------------------------------------------------------------*/
	public void npcDied(Npc npc, long now) {
		
		activeNpcs.remove(npc);
		
		if(npc.getRoom() != null) {
			npc.getRoom().removeOccupant(npc);
		}
		npc.setRoom(null);
		
		if(npc.getSpawn() != null) {
			npc.getSpawn().setCurrent(null);
			npc.getSpawn().setRespawnAt(now + npc.getRespawnSeconds() * 1000L);
		}
	}
	
	/*---------------------------------------------------------------------
	 * respawnDue(now) - Respawn NPCs whose timers have expired
	 *---------------------------------------------------------------------*/
	public List<Npc> respawnDue(long now, NpcCatalog npcs) {
		
		List<Npc> spawned = new ArrayList<Npc>();
		
		for(Room room : rooms.values()) {
			for(Spawn spawn : room.getSpawns()) {
				
				if(spawn.getCurrent() == null && now >= spawn.getRespawnAt()) {
					spawned.add(spawnNpc(spawn, npcs));
				}
			}
		}
		return spawned;
	}
	
	/*---------------------------------------------------------------------
	 * resetItems() - Restock rooms' default items that were taken
	 *---------------------------------------------------------------------*/
	public void resetItems(ItemCatalog items) {
		
		for(Room room : rooms.values()) {
			
			if(!room.getPlayers().isEmpty()) {
				continue;	//don't pop things into existence in front of people
			}
			
			Map<String,Integer> wanted = new HashMap<String,Integer>();
			for(String id : room.getDefaultItemIds()) {
				wanted.merge(id, 1, Integer::sum);
			}
			
			for(Map.Entry<String,Integer> e : wanted.entrySet()) {
				for(int i = room.countItemsWithId(e.getKey()); i < e.getValue(); i++) {
					room.addRoomItem(items.create(e.getKey()));
				}
			}
		}
	}
	
	/*---------------------------------------------------------------------
	 * Getters
	 *---------------------------------------------------------------------*/
	public Room getRoom(String roomId) {
		
		return roomId == null ? null : rooms.get(roomId);
	}
	
	public Zone getZone(String zoneId) {
		
		return map.get(zoneId);
	}
	
	public Collection<Room> getRooms() {
		
		return rooms.values();
	}
	
	public List<Npc> getActiveNpcs() {
		
		return activeNpcs;
	}
	
	public String getName() {
		
		return worldName;
	}
	
	public String getStartRoomId() {
		
		return startRoomId;
	}
	
	public Room getStartRoom() {
		
		return rooms.get(startRoomId);
	}
	
	public Room getRespawnRoom() {
		
		return rooms.get(respawnRoomId);
	}
}
