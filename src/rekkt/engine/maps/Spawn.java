package rekkt.engine.maps;

import rekkt.engine.characters.Npc;

/**
 * 
 * @author nlgatewood
 * @Description A spot where an NPC lives. When the NPC dies, it respawns here
 * 				after its respawn delay.
 *
 */

public class Spawn {
	
	private final String npcId;
	private final Room home;
	private Npc current;
	private long respawnAt;
	
	public Spawn(String npcId, Room home) {
		
		this.npcId = npcId;
		this.home = home;
	}
	
	public String getNpcId() { return npcId; }
	public Room getHome() { return home; }
	public Npc getCurrent() { return current; }
	public void setCurrent(Npc npc) { this.current = npc; }
	public long getRespawnAt() { return respawnAt; }
	public void setRespawnAt(long t) { this.respawnAt = t; }
}
