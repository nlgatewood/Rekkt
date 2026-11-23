package rekkt.engine.maps;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

import org.w3c.dom.Element;

import rekkt.engine.util.XmlUtil;

/**
 * 
 * @author nlgatewood
 * @Description Instance of a zone. Contains Room objects that belong in the zone
 */

public class Zone {
	
	private final String zoneId;
	private final String zoneName;
	private final Map<String,Room> rooms;

	/*---------------------------------------------------------------------
	 * CONSTRUCTOR - Reads src/rekkt/lib/maps/<zoneFile>.xml
	 *---------------------------------------------------------------------*/
	public Zone(String zoneFile) {
		
		rooms = new LinkedHashMap<String,Room>();
		
		Element root = XmlUtil.load("/rekkt/lib/maps/" + zoneFile + ".xml");
		zoneId = XmlUtil.text(root, "zoneid", zoneFile);
		zoneName = XmlUtil.text(root, "zonename", zoneFile);
		
		for(Element roomEl : XmlUtil.children(root, "room")) {
			
			String id = roomEl.getAttribute("id");
			Room room = new Room(id, this,
					XmlUtil.text(roomEl, "xcoord", "0"),
					XmlUtil.text(roomEl, "ycoord", "0"),
					XmlUtil.text(roomEl, "name", id),
					XmlUtil.text(roomEl, "description", ""));
			
			//Exits: <exit id="north">1002</exit>, optionally key="K001" to lock
			for(Element exitEl : XmlUtil.children(roomEl, "exit")) {
				
				String key = exitEl.getAttribute("key");
				room.addExit(new Exit(exitEl.getAttribute("id"), exitEl.getTextContent().strip(), key.isEmpty() ? null : key));
			}
			
			//Items present when the world starts / resets
			for(Element itemEl : XmlUtil.children(roomEl, "item")) {
				room.getDefaultItemIds().add(itemEl.getTextContent().strip());
			}
			
			//NPCs that live here
			for(Element npcEl : XmlUtil.children(roomEl, "npc")) {
				room.getSpawns().add(new Spawn(npcEl.getTextContent().strip(), room));
			}
			
			if(rooms.put(id, room) != null) {
				throw new IllegalStateException("Duplicate room id " + id + " in zone " + zoneFile);
			}
		}
	}
	
	/*---------------------------------------------------------------------
	 * getRoom(String roomId) - Return Room Object
	 *---------------------------------------------------------------------*/
	public Room getRoom(String roomId) {
		
		return rooms.get(roomId);
	}
	
	public Collection<Room> getRooms() {
		
		return rooms.values();
	}
	
	/*---------------------------------------------------------------------
	 * getId() - Return the Zone's ID
	 *---------------------------------------------------------------------*/
	public String getId() {
		
		return zoneId;
	}

	/*---------------------------------------------------------------------
	 * getName() - Return Zone's Name
	 *---------------------------------------------------------------------*/
	public String getName() {
		
		return zoneName;
	}
}
