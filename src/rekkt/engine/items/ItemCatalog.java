package rekkt.engine.items;

import java.util.HashMap;
import java.util.Map;

import org.w3c.dom.Element;

import rekkt.engine.util.XmlUtil;

/**
 * 
 * @author nlgatewood
 * @Description Every item defined in items.xml, keyed by id. create() makes
 * 				a new instance; peek() returns the prototype (read-only use).
 *
 */

public class ItemCatalog {
	
	private final Map<String,Item> prototypes = new HashMap<String,Item>();
	
	/*---------------------------------------------------------------------
	 * CONSTRUCTOR
	 *---------------------------------------------------------------------*/
	public ItemCatalog(String resource) {
		
		Element root = XmlUtil.load(resource);
		
		for(Element e : XmlUtil.children(root, "item")) {
			
			String id = e.getAttribute("id");
			String type = XmlUtil.text(e, "type", "misc");
			String name = XmlUtil.text(e, "name", id);
			String keywords = XmlUtil.text(e, "keywords", "");
			String description = XmlUtil.text(e, "description", "You see nothing special.");
			int value = XmlUtil.integer(e, "value", 0);
			Item item;
			
			switch(type) {
				case "container":
					item = new ContainerItem(id, name, keywords, description, value, XmlUtil.integer(e, "capacity", 4));
					break;
				case "weapon":
					item = new WeaponItem(id, name, keywords, description, value, XmlUtil.integer(e, "damage", 2));
					break;
				case "armor":
					item = new ArmorItem(id, name, keywords, description, value, XmlUtil.text(e, "slot", "body"), XmlUtil.integer(e, "armor", 1));
					break;
				case "food":
					item = new ConsumableItem(id, name, keywords, description, value, XmlUtil.integer(e, "heal", 5), "eat");
					break;
				case "drink":
					item = new ConsumableItem(id, name, keywords, description, value, XmlUtil.integer(e, "heal", 5), "drink");
					break;
				case "key":
					item = new KeyItem(id, name, keywords, description, value);
					break;
				default:
					item = new MiscItem(id, name, keywords, description, value, XmlUtil.bool(e, "fixed", false));
			}
			
			if(prototypes.put(id, item) != null) {
				throw new IllegalStateException("Duplicate item id " + id);
			}
		}
	}
	
	/*---------------------------------------------------------------------
	 * create(id) - New item instance, or null if the id is unknown
	 *---------------------------------------------------------------------*/
	public Item create(String id) {
		
		Item proto = prototypes.get(id);
		return proto == null ? null : proto.copy();
	}
	
	/*---------------------------------------------------------------------
	 * peek(id) - The prototype, for looking up names/prices
	 *---------------------------------------------------------------------*/
	public Item peek(String id) {
		
		return prototypes.get(id);
	}
}
