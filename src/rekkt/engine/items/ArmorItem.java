package rekkt.engine.items;

import java.util.List;

/**
 *
 * @author nlgatewood
 * @Description Something to wear: a helm, body armor or a shield. Each worn
 * 				piece absorbs some damage from every hit you take.
 *
 */

public class ArmorItem extends Item {

	/** Equipment slots, in display order. */
	public static final List<String> SLOTS = List.of("head", "body", "shield");

	private final String slot;
	private final int armor;

	/*---------------------------------------------------------------------
	 * CONSTRUCTOR
	 *---------------------------------------------------------------------*/
	public ArmorItem(String id, String name, String keywords, String description, int value, String slot, int armor) {

		super(id, name, keywords, description, value, false);

		if(!SLOTS.contains(slot)) {
			throw new IllegalStateException("Armor " + id + " has unknown slot '" + slot + "' (use " + SLOTS + ")");
		}
		this.slot = slot;
		this.armor = armor;
	}

	private ArmorItem(ArmorItem other) {

		super(other);
		this.slot = other.slot;
		this.armor = other.armor;
	}

	@Override
	public Item copy() {

		return new ArmorItem(this);
	}

	@Override
	public String getDetails() {

		return "[armor: " + slot + ", +" + armor + "]";
	}

	public String getSlot() {

		return slot;
	}

	public int getArmor() {

		return armor;
	}
}
