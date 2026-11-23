package rekkt.engine.characters;

import java.util.Random;

import rekkt.engine.items.ContainerItem;
import rekkt.engine.items.Item;
import rekkt.engine.items.WeaponItem;
import rekkt.engine.util.Text;
import rekkt.net.Connection;

/**
 * 
 * @author nlgatewood
 * @Description A connected human player. Output is buffered and flushed
 * 				(followed by a prompt) once per command or game tick.
 *
 */

public class Player extends Character {
	
	public static final int BASE_CAPACITY = 8;
	public static final int MAX_BAGS = 4;
	public static final int HP_PER_LEVEL = 10;
	
	private int id;
	private String passwordHash;
	private int level = 1;
	private int xp;
	private int gold;
	private WeaponItem wielded;
	private boolean color = true;
	
	private Connection connection;
	private final StringBuilder pending = new StringBuilder();
	private boolean atPrompt;
	private boolean needPrompt;
	
	/*---------------------------------------------------------------------
	 * CONSTRUCTOR
	 *---------------------------------------------------------------------*/
	public Player(String name, int maxHp) {
		
		super(name, maxHp);
	}
	
	/*---------------------------------------------------------------------
	 * send(text) - Queue a line of output for this player
	 *---------------------------------------------------------------------*/
	@Override
	public void send(String text) {
		
		pending.append(text).append('\n');
	}
	
	/*---------------------------------------------------------------------
	 * onInput() - Player just pressed enter; cursor is on a fresh line
	 *---------------------------------------------------------------------*/
	public void onInput() {
		
		atPrompt = false;
		needPrompt = true;
	}
	
	/*---------------------------------------------------------------------
	 * flush() - Write queued output and a fresh prompt to the connection
	 *---------------------------------------------------------------------*/
	public void flush() {
		
		flush(true);
	}
	
	public void flush(boolean withPrompt) {
		
		if(connection == null || (pending.length() == 0 && !needPrompt)) {
			return;
		}
		
		StringBuilder sb = new StringBuilder();
		
		//Async message arriving while the player sits at a prompt: new line first
		if(atPrompt) {
			sb.append('\n');
		}
		sb.append(pending);
		if(withPrompt) {
			sb.append(prompt());
		}
		connection.send(sb.toString());
		
		pending.setLength(0);
		atPrompt = true;
		needPrompt = false;
	}
	
	private String prompt() {
		
		String p = "{g}[" + getHp() + "/" + getMaxHp() + "hp]{x} ";
		Character target = getFighting();
		
		if(target != null) {
			p += "{r}[" + target.getName() + ": " + Math.max(0, target.getHp() * 100 / target.getMaxHp()) + "%]{x} ";
		}
		return p + "> ";
	}
	
	@Override
	public boolean matches(String query) {
		
		return Text.matches(query, getName(), null);
	}
	
	/*---------------------------------------------------------------------
	 * rollDamage() - 1..weapon damage (2 for fists), plus half your level
	 *---------------------------------------------------------------------*/
	@Override
	public int rollDamage(Random rng) {
		
		int weaponDamage = wielded != null ? wielded.getDamage() : 2;
		return 1 + rng.nextInt(weaponDamage) + level / 2;
	}
	
	/*---------------------------------------------------------------------
	 * canCarry() - Bags don't take a slot, but you can only carry 4.
	 * 				Everything else must fit in BASE_CAPACITY + bag sizes.
	 *---------------------------------------------------------------------*/
	@Override
	public boolean canCarry(Item item) {
		
		if(item instanceof ContainerItem) {
			return getBagCount() < MAX_BAGS;
		}
		return getItemCount() < getCapacity();
	}
	
	/*---------------------------------------------------------------------
	 * canRemove(item) - Removing a bag must not leave items with no space
	 *---------------------------------------------------------------------*/
	public boolean canRemove(Item item) {
		
		if(item instanceof ContainerItem) {
			return getItemCount() <= getCapacity() - ((ContainerItem) item).getContainerSize();
		}
		return true;
	}
	
	@Override
	public boolean removeInventoryItem(Item item) {
		
		if(item == wielded) {
			wielded = null;
		}
		return super.removeInventoryItem(item);
	}
	
	/*---------------------------------------------------------------------
	 * getTotalContainerSize() - Returns the total size of all containers
	 *---------------------------------------------------------------------*/
	public int getTotalContainerSize() {
		
		int totalSize = 0;
		
		for(Item item : inventory) {
			if(item instanceof ContainerItem) {
				totalSize += ((ContainerItem) item).getContainerSize();
			}
		}
		return totalSize;
	}
	
	public int getCapacity() {
		
		return BASE_CAPACITY + getTotalContainerSize();
	}
	
	public int getBagCount() {
		
		int n = 0;
		for(Item item : inventory) {
			if(item instanceof ContainerItem) {
				n++;
			}
		}
		return n;
	}
	
	public int getItemCount() {
		
		return inventory.size() - getBagCount();
	}
	
	/*---------------------------------------------------------------------
	 * gainXp(amount) - Returns number of levels gained
	 *---------------------------------------------------------------------*/
	public int gainXp(int amount) {
		
		int levels = 0;
		xp += amount;
		
		while(xp >= getXpToNextLevel()) {
			level++;
			levels++;
			setMaxHp(getMaxHp() + HP_PER_LEVEL);
		}
		if(levels > 0) {
			setHp(getMaxHp());
		}
		return levels;
	}
	
	public int getXpToNextLevel() {
		
		//Cumulative: 100 for level 2, 300 for 3, 600 for 4...
		return 50 * level * (level + 1);
	}
	
	/*---------------------------------------------------------------------
	 * Getters / setters
	 *---------------------------------------------------------------------*/
	public int getId() { return id; }
	public void setId(int id) { this.id = id; }
	public String getPasswordHash() { return passwordHash; }
	public void setPasswordHash(String h) { this.passwordHash = h; }
	public int getLevel() { return level; }
	public void setLevel(int level) { this.level = level; }
	public int getXp() { return xp; }
	public void setXp(int xp) { this.xp = xp; }
	public int getGold() { return gold; }
	public void setGold(int gold) { this.gold = Math.max(0, gold); }
	public void addGold(int amount) { setGold(gold + amount); }
	public WeaponItem getWielded() { return wielded; }
	public void setWielded(WeaponItem w) { this.wielded = w; }
	public void setMaxHpDirect(int maxHp) { setMaxHp(maxHp); }
	
	public boolean isColor() {
		
		return color;
	}
	
	public void setColor(boolean color) {
		
		this.color = color;
		if(connection != null) {
			connection.setColor(color);
		}
	}
	
	public Connection getConnection() {
		
		return connection;
	}
	
	public void setConnection(Connection connection) {
		
		this.connection = connection;
		if(connection != null) {
			connection.setColor(color);
			atPrompt = false;
			needPrompt = true;
		}
	}
}
