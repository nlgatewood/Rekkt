package rekkt.engine.quests;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.w3c.dom.Element;

import rekkt.engine.util.XmlUtil;

/**
 *
 * @author nlgatewood
 * @Description Every quest defined in quests.xml, in file order
 *
 */

public class QuestCatalog {

	private final Map<String,Quest> quests = new LinkedHashMap<String,Quest>();

	/*---------------------------------------------------------------------
	 * CONSTRUCTOR
	 *---------------------------------------------------------------------*/
	public QuestCatalog(String resource) {

		Element root = XmlUtil.load(resource);

		for(Element e : XmlUtil.children(root, "quest")) {

			String id = e.getAttribute("id");
			Element kill = XmlUtil.child(e, "kill");
			Element collect = XmlUtil.child(e, "collect");

			if((kill == null) == (collect == null)) {
				throw new IllegalStateException("Quest " + id + " needs exactly one <kill> or <collect> objective");
			}

			Quest.Objective objective = kill != null ? Quest.Objective.KILL : Quest.Objective.COLLECT;
			Element obj = kill != null ? kill : collect;
			String target = kill != null ? obj.getAttribute("npc") : obj.getAttribute("item");
			Element reward = XmlUtil.child(e, "reward");
			String requires = XmlUtil.text(e, "requires", null);
			String rewardItem = reward == null ? "" : reward.getAttribute("item");

			Quest q = new Quest(id,
					XmlUtil.text(e, "name", id),
					XmlUtil.text(e, "giver", null),
					XmlUtil.text(e, "summary", ""),
					XmlUtil.text(e, "offer", ""),
					XmlUtil.text(e, "done", ""),
					XmlUtil.integer(e, "minlevel", 1),
					requires == null || requires.isEmpty() ? null : requires,
					objective,
					target,
					intAttr(obj, "count", 1),
					reward == null ? 0 : intAttr(reward, "xp", 0),
					reward == null ? 0 : intAttr(reward, "gold", 0),
					rewardItem.isEmpty() ? null : rewardItem);

			if(q.giverId() == null) {
				throw new IllegalStateException("Quest " + id + " has no <giver>");
			}
			if(quests.put(id, q) != null) {
				throw new IllegalStateException("Duplicate quest id " + id);
			}
		}

		for(Quest q : quests.values()) {
			if(q.requiresId() != null && !quests.containsKey(q.requiresId())) {
				throw new IllegalStateException("Quest " + q.id() + " requires unknown quest " + q.requiresId());
			}
		}
	}

	private static int intAttr(Element e, String name, int def) {

		String v = e.getAttribute(name);
		return v.isEmpty() ? def : Integer.parseInt(v.strip());
	}

	public Quest get(String id) {

		return quests.get(id);
	}

	public Collection<Quest> all() {

		return quests.values();
	}

	public List<Quest> offeredBy(String npcTemplateId) {

		List<Quest> out = new ArrayList<Quest>();
		for(Quest q : quests.values()) {
			if(q.giverId().equals(npcTemplateId)) {
				out.add(q);
			}
		}
		return out;
	}
}
