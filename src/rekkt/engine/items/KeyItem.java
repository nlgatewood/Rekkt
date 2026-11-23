package rekkt.engine.items;

/**
 * 
 * @author nlgatewood
 * @Description Opens locked exits. Carrying it is enough.
 *
 */

public class KeyItem extends Item {
	
	/*---------------------------------------------------------------------
	 * CONSTRUCTOR
	 *---------------------------------------------------------------------*/
	public KeyItem(String id, String name, String keywords, String description, int value) {
		
		super(id, name, keywords, description, value, false);
	}
	
	private KeyItem(KeyItem other) {
		
		super(other);
	}
	
	@Override
	public Item copy() {
		
		return new KeyItem(this);
	}
	
	@Override
	public String getDetails() {
		
		return "[key: opens a locked passage somewhere]";
	}
}
