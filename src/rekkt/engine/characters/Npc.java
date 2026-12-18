package rekkt.engine.characters;

import java.util.List;
import java.util.Random;

import rekkt.engine.items.Item;
import rekkt.engine.maps.Spawn;
import rekkt.engine.util.Text;

/**
 * 
 * @author nlgatewood
 * @Description A non-player character: shopkeepers, townsfolk and monsters.
 * 				Defined in npcs.xml, created through NpcCatalog.
 *
 */

public class Npc extends Character {
	
	/** An item an NPC drops on death, with a percent chance. */
	public record Loot(String itemId, int chance) {}
	
	private final String templateId;
	private final String keywords;
	private final String roomDescription;
	private final String description;
	private final int damage;
	private final int xpValue;
	private final int goldValue;
	private final int respawnSeconds;
	private final boolean hostile;
	private final boolean aggressive;
	private final boolean wanders;
	private final List<String> dialogue;
	private final List<String> shopItems;
	private final List<Loot> loot;
	private final int inventoryLimit = 5;
	private int dialogueIndex;
	private Spawn spawn;
	
	/*---------------------------------------------------------------------
	 * CONSTRUCTOR
	 *---------------------------------------------------------------------*/
	public Npc(String templateId, String name, String keywords, String roomDescription, String description,
			   int maxHp, int damage, int xpValue, int goldValue, int respawnSeconds,
			   boolean hostile, boolean aggressive, boolean wanders,
			   List<String> dialogue, List<String> shopItems, List<Loot> loot) {
		
		super(name, maxHp);
		this.templateId = templateId;
		this.keywords = keywords;
		this.roomDescription = roomDescription;
		this.description = description;
		this.damage = damage;
		this.xpValue = xpValue;
		this.goldValue = goldValue;
		this.respawnSeconds = respawnSeconds;
		this.hostile = hostile;
		this.aggressive = aggressive;
		this.wanders = wanders;
		this.dialogue = List.copyOf(dialogue);
		this.shopItems = List.copyOf(shopItems);
		this.loot = List.copyOf(loot);
	}
	
	/*---------------------------------------------------------------------
	 * copy() - New live instance from a prototype
	 *---------------------------------------------------------------------*/
	public Npc copy() {
		
		return new Npc(templateId, getName(), keywords, roomDescription, description, getMaxHp(), damage,
					   xpValue, goldValue, respawnSeconds, hostile, aggressive, wanders, dialogue, shopItems, loot);
	}
	
	@Override
	public void send(String text) {
		//NPCs don't read
	}
	
	@Override
	public boolean matches(String query) {
		
		return Text.matches(query, getName(), keywords);
	}
	
	@Override
	public int rollDamage(Random rng) {
		
		return 1 + rng.nextInt(Math.max(1, damage));
	}
	
	/*---------------------------------------------------------------------
	 * canCarry() - NPCs can hold a few things players give them
	 *---------------------------------------------------------------------*/
	@Override
	public boolean canCarry(Item item) {
		
		return getInventorySize() < inventoryLimit;
	}
	
	/*---------------------------------------------------------------------
	 * nextDialogue() - Cycles through this NPC's lines; null if mute
	 *---------------------------------------------------------------------*/
	public String nextDialogue() {
		
		if(dialogue.isEmpty()) {
			return null;
		}
		return dialogue.get(dialogueIndex++ % dialogue.size());
	}
	
	public String getTemplateId() { return templateId; }
	public String getRoomDescription() { return roomDescription; }
	public String getDescription() { return description; }
	public int getMaxDamage() { return damage; }
	public int getXpValue() { return xpValue; }
	public int getGoldValue() { return goldValue; }
	public int getRespawnSeconds() { return respawnSeconds; }
	public boolean isHostile() { return hostile; }
	public boolean isAggressive() { return aggressive; }
	public boolean wanders() { return wanders; }
	public List<String> getShopItems() { return shopItems; }
	public boolean isShopkeeper() { return !shopItems.isEmpty(); }
	public List<Loot> getLoot() { return loot; }
	public Spawn getSpawn() { return spawn; }
	public void setSpawn(Spawn spawn) { this.spawn = spawn; }
}
