package rekkt.engine.characters;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import rekkt.engine.items.Item;
import rekkt.engine.maps.Room;

/**
 * 
 * @author nlgatewood
 * @Description Anything with a name, hit points and an inventory that lives
 * 				in a room: players and NPCs.
 *
 */

public abstract class Character {
	
	private final String name;
	protected final List<Item> inventory;
	private int hp;
	private int maxHp;
	private Room room;
	private Character fighting;
	private int stunnedRounds;

	/*---------------------------------------------------------------------
	 * CONSTRUCTOR
	 *---------------------------------------------------------------------*/
	public Character(String name, int maxHp) {
		
		this.name = name;
		this.maxHp = maxHp;
		this.hp = maxHp;
		inventory = new ArrayList<Item>();
	}
	
	/*---------------------------------------------------------------------
	 * send(text) - Deliver a line of text to this character (no-op for NPCs)
	 *---------------------------------------------------------------------*/
	public abstract void send(String text);
	
	/*---------------------------------------------------------------------
	 * matches(query) - Does the given word refer to this character?
	 *---------------------------------------------------------------------*/
	public abstract boolean matches(String query);
	
	/*---------------------------------------------------------------------
	 * rollDamage(rng) - Damage dealt by one successful hit
	 *---------------------------------------------------------------------*/
	public abstract int rollDamage(Random rng);
	
	/*---------------------------------------------------------------------
	 * canCarry(item) - Is there room for this item?
	 *---------------------------------------------------------------------*/
	public abstract boolean canCarry(Item item);
	
	/*---------------------------------------------------------------------
	 * addInventoryItem(Item item) - Add to inventory if there's room
	 *---------------------------------------------------------------------*/
	public boolean addInventoryItem(Item item) {
	
		if(!canCarry(item)) {
			return false;
		}
		inventory.add(item);
		return true;
	}
	
	/*---------------------------------------------------------------------
	 * forceAddInventoryItem(item) - Add ignoring limits (loading saves)
	 *---------------------------------------------------------------------*/
	public void forceAddInventoryItem(Item item) {
		
		inventory.add(item);
	}
	
	/*---------------------------------------------------------------------
	 * findInventoryItem(query) - Find (without removing) an item by name
	 *---------------------------------------------------------------------*/
	public Item findInventoryItem(String query) {
	
		for(Item item : inventory) {
			if(item.matches(query)) {
				return item;
			}
		}
		return null;
	}
	
	/*---------------------------------------------------------------------
	 * removeInventoryItem(item) - Remove this exact item from inventory
	 *---------------------------------------------------------------------*/
	public boolean removeInventoryItem(Item item) {
		
		return inventory.remove(item);
	}
	
	/*---------------------------------------------------------------------
	 * hasItemWithId(id) - Used for keys
	 *---------------------------------------------------------------------*/
	public Item findItemById(String id) {
		
		for(Item item : inventory) {
			if(item.getId().equals(id)) {
				return item;
			}
		}
		return null;
	}

	public List<Item> getInventory() {
		
		return Collections.unmodifiableList(inventory);
	}

	/*---------------------------------------------------------------------
	 * getInventorySize() - Get number of items in Inventory
	 *---------------------------------------------------------------------*/
	public int getInventorySize() {
		
		return inventory.size();
	}
	
	/*---------------------------------------------------------------------
	 * Hit points
	 *---------------------------------------------------------------------*/
	public int getHp() {
		
		return hp;
	}
	
	public int getMaxHp() {
		
		return maxHp;
	}
	
	public void setHp(int hp) {
		
		this.hp = Math.min(hp, maxHp);
	}
	
	protected void setMaxHp(int maxHp) {
		
		this.maxHp = maxHp;
	}
	
	public void damage(int amount) {
		
		hp -= amount;
	}
	
	/*---------------------------------------------------------------------
	 * heal(amount) - Returns how many hit points were actually restored
	 *---------------------------------------------------------------------*/
	public int heal(int amount) {
		
		int before = hp;
		hp = Math.min(maxHp, hp + amount);
		return hp - before;
	}
	
	public boolean isAlive() {
		
		return hp > 0;
	}
	
	/*---------------------------------------------------------------------
	 * healthDescription() - "is in perfect health", "is badly wounded"...
	 *---------------------------------------------------------------------*/
	public String healthDescription() {
		
		int pct = maxHp <= 0 ? 0 : hp * 100 / maxHp;
		
		if(pct >= 100) return "is in perfect health";
		if(pct >= 75)  return "has a few scratches";
		if(pct >= 50)  return "is wounded";
		if(pct >= 25)  return "is badly wounded";
		return "is near death";
	}
	
	/*---------------------------------------------------------------------
	 * Location and combat
	 *---------------------------------------------------------------------*/
	public Room getRoom() {
		
		return room;
	}
	
	public void setRoom(Room room) {
		
		this.room = room;
	}
	
	public Character getFighting() {
		
		return fighting;
	}
	
	public void setFighting(Character fighting) {
		
		this.fighting = fighting;
	}
	
	/*---------------------------------------------------------------------
	 * Stun - a stunned character loses its next attack(s)
	 *---------------------------------------------------------------------*/
	public int getStunnedRounds() {
		
		return stunnedRounds;
	}
	
	public void setStunnedRounds(int rounds) {
		
		this.stunnedRounds = Math.max(0, rounds);
	}
	
	/*---------------------------------------------------------------------
	 * getName() - Return Characters Name
	 *---------------------------------------------------------------------*/
	public String getName() {
		
		return name;
	}
}
