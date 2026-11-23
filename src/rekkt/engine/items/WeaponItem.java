package rekkt.engine.items;

/**
 * 
 * @author nlgatewood
 * @Description Something to hit things with. 'wield' it to use it in combat.
 *
 */

public class WeaponItem extends Item {
	
	private final int damage;
	
	/*---------------------------------------------------------------------
	 * CONSTRUCTOR
	 *---------------------------------------------------------------------*/
	public WeaponItem(String id, String name, String keywords, String description, int value, int damage) {
		
		super(id, name, keywords, description, value, false);
		this.damage = damage;
	}
	
	private WeaponItem(WeaponItem other) {
		
		super(other);
		this.damage = other.damage;
	}
	
	@Override
	public Item copy() {
		
		return new WeaponItem(this);
	}
	
	@Override
	public String getDetails() {
		
		return "[weapon: damage 1-" + damage + "]";
	}
	
	/*---------------------------------------------------------------------
	 * getDamage() - Maximum weapon damage per hit
	 *---------------------------------------------------------------------*/
	public int getDamage() {
		
		return damage;
	}
}
