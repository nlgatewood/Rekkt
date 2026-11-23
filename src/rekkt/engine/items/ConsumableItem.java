package rekkt.engine.items;

/**
 * 
 * @author nlgatewood
 * @Description Food or drink. Consumed on use and restores hit points.
 *
 */

public class ConsumableItem extends Item {
	
	private final int healAmount;
	private final String verb;
	
	/*---------------------------------------------------------------------
	 * CONSTRUCTOR - verb is "eat" or "drink"
	 *---------------------------------------------------------------------*/
	public ConsumableItem(String id, String name, String keywords, String description, int value, int healAmount, String verb) {
		
		super(id, name, keywords, description, value, false);
		this.healAmount = healAmount;
		this.verb = verb;
	}
	
	private ConsumableItem(ConsumableItem other) {
		
		super(other);
		this.healAmount = other.healAmount;
		this.verb = other.verb;
	}
	
	@Override
	public Item copy() {
		
		return new ConsumableItem(this);
	}
	
	@Override
	public String getDetails() {
		
		return "[" + verb + ": restores " + healAmount + " hp]";
	}
	
	public int getHealAmount() {
		
		return healAmount;
	}
	
	public String getVerb() {
		
		return verb;
	}
}
