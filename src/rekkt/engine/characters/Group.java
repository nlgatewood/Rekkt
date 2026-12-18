package rekkt.engine.characters;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 *
 * @author nlgatewood
 * @Description A party of adventurers. Members in the same room share the
 * 				experience and gold from kills, and get quest credit together.
 * 				Groups live only while their members are online.
 *
 */

public class Group {

	public static final int MAX_SIZE = 6;

	private final List<Player> members = new ArrayList<Player>();

	/*---------------------------------------------------------------------
	 * CONSTRUCTOR - The first member is the leader
	 *---------------------------------------------------------------------*/
	public Group(Player leader) {

		add(leader);
	}

	public void add(Player p) {

		if(!members.contains(p)) {
			members.add(p);
			p.setGroup(this);
		}
	}

	/*---------------------------------------------------------------------
	 * remove(p) - If the leader leaves, the next member takes over
	 *---------------------------------------------------------------------*/
	public void remove(Player p) {

		members.remove(p);
		if(p.getGroup() == this) {
			p.setGroup(null);
		}
	}

	public Player getLeader() {

		return members.isEmpty() ? null : members.get(0);
	}

	public boolean isLeader(Player p) {

		return getLeader() == p;
	}

	public List<Player> getMembers() {

		return Collections.unmodifiableList(members);
	}

	public int size() {

		return members.size();
	}

	public boolean isFull() {

		return members.size() >= MAX_SIZE;
	}

	/*---------------------------------------------------------------------
	 * send(text, exclude) - Message every member except one
	 *---------------------------------------------------------------------*/
	public void send(String text, Player exclude) {

		for(Player m : members) {
			if(m != exclude) {
				m.send(text);
			}
		}
	}
}
