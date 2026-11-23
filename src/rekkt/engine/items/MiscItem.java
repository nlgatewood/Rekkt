package rekkt.engine.items;

/**
 * 
 * @author nlgatewood
 *
 */

public class MiscItem extends Item {

	/*---------------------------------------------------------------------
	 * CONSTRUCTOR
	 *---------------------------------------------------------------------*/
	public MiscItem(String id, String name, String keywords, String description, int value, boolean fixed) {
		
		super(id, name, keywords, description, value, fixed);
	}
	
	private MiscItem(MiscItem other) {
		
		super(other);
	}
	
	@Override
	public Item copy() {
		
		return new MiscItem(this);
	}
}
