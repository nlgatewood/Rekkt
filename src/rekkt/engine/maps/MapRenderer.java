package rekkt.engine.maps;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import rekkt.engine.characters.Character;
import rekkt.engine.characters.Npc;
import rekkt.engine.characters.Player;

/**
 *
 * @author nlgatewood
 * @Description Draws a small ASCII map of the rooms around a player by
 * 				walking exits outward (north/south/east/west) from where they
 * 				stand. Rooms that don't fit a flat grid are simply left out.
 *
 * 				  [ ]-[!]
 * 				   |   |
 * 				  [*]-[ ]-[@]
 *
 */

public final class MapRenderer {

	private static final int RADIUS_X = 3;
	private static final int RADIUS_Y = 2;

	private MapRenderer() {}

	private record Pos(int x, int y) {}

	/*---------------------------------------------------------------------
	 * render(viewer, world, color) - Map lines around the viewer. With
	 * 		color, markers get color tokens; without, it's plain text.
	 *---------------------------------------------------------------------*/
	public static List<String> render(Player viewer, WorldMap world, boolean color) {

		Room here = viewer.getRoom();
		Map<Pos,Room> grid = new HashMap<Pos,Room>();
		Map<Room,Pos> placed = new HashMap<Room,Pos>();
		Deque<Room> queue = new ArrayDeque<Room>();

		grid.put(new Pos(0, 0), here);
		placed.put(here, new Pos(0, 0));
		queue.add(here);

		while(!queue.isEmpty()) {

			Room r = queue.poll();
			Pos p = placed.get(r);

			for(Exit e : r.getExits()) {

				Pos np = step(p, e.direction());
				if(np == null || Math.abs(np.x()) > RADIUS_X || Math.abs(np.y()) > RADIUS_Y) {
					continue;
				}
				Room target = world.getRoom(e.targetRoomId());
				if(target == null || placed.containsKey(target) || grid.containsKey(np)) {
					continue;
				}
				grid.put(np, target);
				placed.put(target, np);
				queue.add(target);
			}
		}

		int minX = 0, maxX = 0, minY = 0, maxY = 0;
		for(Pos p : grid.keySet()) {
			minX = Math.min(minX, p.x());
			maxX = Math.max(maxX, p.x());
			minY = Math.min(minY, p.y());
			maxY = Math.max(maxY, p.y());
		}

		int width = (maxX - minX) * 4 + 3;
		List<String> lines = new ArrayList<String>();

		for(int y = minY; y <= maxY; y++) {

			StringBuilder rooms = new StringBuilder();
			char[] links = blank(width);

			for(int x = minX; x <= maxX; x++) {

				Room r = grid.get(new Pos(x, y));
				int col = (x - minX) * 4;

				pad(rooms, col);
				if(r == null) {
					rooms.append("   ");
				}
				else {
					rooms.append('[').append(marker(r, viewer, color)).append(']');

					Room east = grid.get(new Pos(x + 1, y));
					if(east != null && leadsTo(r, "east", east)) {
						rooms.append('-');
					}
					Room south = grid.get(new Pos(x, y + 1));
					if(south != null && leadsTo(r, "south", south)) {
						links[col + 1] = '|';
					}
				}
			}
			lines.add(rstrip(rooms.toString()));
			if(y < maxY) {
				lines.add(rstrip(new String(links)));
			}
		}
		return lines;
	}

	/*---------------------------------------------------------------------
	 * legend(color) - What the markers mean
	 *---------------------------------------------------------------------*/
	public static String legend(boolean color) {

		return color ? "{Y}*{x} you  {M}@{x} adventurer  {R}!{x} danger  {c}${x} shop  {g}+{x} stairs"
					 : "* you  @ adventurer  ! danger  $ shop  + stairs";
	}

	private static String marker(Room r, Player viewer, boolean color) {

		if(r == viewer.getRoom()) {
			return color ? "{Y}*{x}" : "*";
		}

		boolean danger = false, player = false, shop = false;

		for(Character c : r.getOccupants()) {
			if(c instanceof Npc) {
				Npc n = (Npc) c;
				danger |= n.isAggressive();
				shop |= n.isShopkeeper();
			}
			else if(c instanceof Player) {
				player = true;
			}
		}

		if(danger) return color ? "{R}!{x}" : "!";
		if(player) return color ? "{M}@{x}" : "@";
		if(shop)   return color ? "{c}${x}" : "$";
		if(r.getExit("up") != null || r.getExit("down") != null) {
			return color ? "{g}+{x}" : "+";
		}
		return " ";
	}

	private static boolean leadsTo(Room from, String dir, Room to) {

		Exit e = from.getExit(dir);
		return e != null && e.targetRoomId().equals(to.getId());
	}

	private static Pos step(Pos p, String dir) {

		switch(dir) {
			case "north": return new Pos(p.x(), p.y() - 1);
			case "south": return new Pos(p.x(), p.y() + 1);
			case "east":  return new Pos(p.x() + 1, p.y());
			case "west":  return new Pos(p.x() - 1, p.y());
			default:      return null;	//up/down aren't drawn
		}
	}

	/** Pad a row to a column, counting only visible characters (not color tokens). */
	private static void pad(StringBuilder sb, int col) {

		int visible = sb.toString().replaceAll("\\{.\\}", "").length();
		for(int i = visible; i < col; i++) {
			sb.append(' ');
		}
	}

	private static char[] blank(int n) {

		char[] c = new char[n];
		java.util.Arrays.fill(c, ' ');
		return c;
	}

	private static String rstrip(String s) {

		return s.replaceAll("\\s+$", "");
	}
}
