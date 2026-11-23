package rekkt.engine.items;

import rekkt.engine.util.Text;

/**
 * 
 * @author nlgatewood
 * @Description Base class for anything that can lie in a room or a pack.
 * 				Item instances are created from prototypes in ItemCatalog.
 *
 */

public abstract class Item {
	
	private final String id;
	private final String name;
	private final String keywords;
	private final String description;
	private final int value;
	private final boolean fixed;
	
	/*---------------------------------------------------------------------
	 * CONSTRUCTOR
	 *---------------------------------------------------------------------*/
	protected Item(String id, String name, String keywords, String description, int value, boolean fixed) {
		
		this.id = id;
		this.name = name;
		this.keywords = keywords;
		this.description = description;
		this.value = value;
		this.fixed = fixed;
	}
	
	protected Item(Item other) {
		
		this(other.id, other.name, other.keywords, other.description, other.value, other.fixed);
	}
	
	/*---------------------------------------------------------------------
	 * copy() - Create a fresh instance of this item
	 *---------------------------------------------------------------------*/
	public abstract Item copy();
	
	/*---------------------------------------------------------------------
	 * getDetails() - Extra info shown when the item is examined
	 *---------------------------------------------------------------------*/
	public String getDetails() {
		
		return null;
	}
	
	/*---------------------------------------------------------------------
	 * matches(query) - Does the player's word(s) refer to this item?
	 *---------------------------------------------------------------------*/
	public boolean matches(String query) {
		
		return Text.matches(query, name, keywords);
	}
	
	public String getId() {
		
		return id;
	}
	
	/*---------------------------------------------------------------------
	 * getName() - Return Item's Name ("a rusty dagger")
	 *---------------------------------------------------------------------*/
	public String getName() {
		
		return name;
	}
	
	/*---------------------------------------------------------------------
	 * getDescription() - Return Item's description
	 *---------------------------------------------------------------------*/
	public String getDescription() {
		
		return description;
	}
	
	/*---------------------------------------------------------------------
	 * getValue() - Price in gold at a shop (shops buy back at half)
	 *---------------------------------------------------------------------*/
	public int getValue() {
		
		return value;
	}
	
	/*---------------------------------------------------------------------
	 * isFixed() - Fixed items (fountains, notice boards) can't be taken
	 *---------------------------------------------------------------------*/
	public boolean isFixed() {
		
		return fixed;
	}
}
