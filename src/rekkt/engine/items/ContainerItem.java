package rekkt.engine.items;

/**
 * 
 * @author nlgatewood
 * @Description A bag. Carrying one increases how many items a player can hold.
 *
 */

public class ContainerItem extends Item {
	
	private final int containerSize;
	
	/*---------------------------------------------------------------------
	 * CONSTRUCTOR
	 *---------------------------------------------------------------------*/
	public ContainerItem(String id, String name, String keywords, String description, int value, int containerSize) {
		
		super(id, name, keywords, description, value, false);
		this.containerSize = containerSize;
	}
	
	private ContainerItem(ContainerItem other) {
		
		super(other);
		this.containerSize = other.containerSize;
	}
	
	@Override
	public Item copy() {
		
		return new ContainerItem(this);
	}
	
	@Override
	public String getDetails() {
		
		return "[bag: holds " + containerSize + " more items]";
	}
	
	/*---------------------------------------------------------------------
	 * getContainerSize() - Get the size of the container
	 *---------------------------------------------------------------------*/
	public int getContainerSize() {
		
		return containerSize;
	}
}
