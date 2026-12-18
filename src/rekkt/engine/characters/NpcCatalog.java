package rekkt.engine.characters;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.w3c.dom.Element;

import rekkt.engine.util.Text;
import rekkt.engine.util.XmlUtil;

/**
 * 
 * @author nlgatewood
 * @Description Every NPC defined in npcs.xml, keyed by id
 *
 */

public class NpcCatalog {
	
	private final Map<String,Npc> prototypes = new HashMap<String,Npc>();
	
	/*---------------------------------------------------------------------
	 * CONSTRUCTOR
	 *---------------------------------------------------------------------*/
	public NpcCatalog(String resource) {
		
		Element root = XmlUtil.load(resource);
		
		for(Element e : XmlUtil.children(root, "npc")) {
			
			String id = e.getAttribute("id");
			String name = XmlUtil.text(e, "name", id);
			
			List<String> dialogue = new ArrayList<String>();
			Element d = XmlUtil.child(e, "dialogue");
			if(d != null) {
				for(Element line : XmlUtil.children(d, "line")) {
					dialogue.add(Text.collapse(line.getTextContent()));
				}
			}
			
			List<String> shop = new ArrayList<String>();
			Element s = XmlUtil.child(e, "shop");
			if(s != null) {
				for(Element item : XmlUtil.children(s, "item")) {
					shop.add(item.getTextContent().strip());
				}
			}
			
			List<Npc.Loot> loot = new ArrayList<Npc.Loot>();
			Element l = XmlUtil.child(e, "loot");
			if(l != null) {
				for(Element item : XmlUtil.children(l, "item")) {
					String chance = item.getAttribute("chance");
					loot.add(new Npc.Loot(item.getTextContent().strip(), chance.isEmpty() ? 100 : Integer.parseInt(chance)));
				}
			}
			
			Npc npc = new Npc(id, name,
					XmlUtil.text(e, "keywords", ""),
					XmlUtil.text(e, "roomdesc", Text.cap(name) + " is here."),
					XmlUtil.text(e, "description", "You see nothing special."),
					XmlUtil.integer(e, "hp", 20),
					XmlUtil.integer(e, "damage", 3),
					XmlUtil.integer(e, "xp", 0),
					XmlUtil.integer(e, "gold", 0),
					XmlUtil.integer(e, "respawn", 90),
					XmlUtil.bool(e, "hostile", false),
					XmlUtil.bool(e, "aggressive", false),
					XmlUtil.bool(e, "wanders", false),
					dialogue, shop, loot);
			
			if(prototypes.put(id, npc) != null) {
				throw new IllegalStateException("Duplicate npc id " + id);
			}
		}
	}
	
	/*---------------------------------------------------------------------
	 * create(id) - New live NPC, or null if unknown
	 *---------------------------------------------------------------------*/
	public Npc create(String id) {
		
		Npc proto = prototypes.get(id);
		return proto == null ? null : proto.copy();
	}
	
	public boolean has(String id) {
		
		return prototypes.containsKey(id);
	}
	
	public List<String> getShopItemIds() {
		
		List<String> ids = new ArrayList<String>();
		for(Npc n : prototypes.values()) {
			ids.addAll(n.getShopItems());
		}
		return ids;
	}
	
	public List<String> getLootItemIds() {
		
		List<String> ids = new ArrayList<String>();
		for(Npc n : prototypes.values()) {
			for(Npc.Loot l : n.getLoot()) {
				ids.add(l.itemId());
			}
		}
		return ids;
	}
}
