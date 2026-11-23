package rekkt.engine.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 *
 * @author nlgatewood
 * @Description Small text helpers: keyword matching, wrapping, list formatting
 *
 */

public final class Text {

	public static final int WIDTH = 78;

	private Text() {}

	/*---------------------------------------------------------------------
	 * collapse(s) - Collapse whitespace (XML descriptions span lines)
	 *---------------------------------------------------------------------*/
	public static String collapse(String s) {

		return s == null ? "" : s.strip().replaceAll("\\s+", " ");
	}

	/*---------------------------------------------------------------------
	 * sanitizeInput(s) - Clean a line typed by a player before the game
	 * 		uses it. Removes control characters (ESC, BEL, DEL, C1 codes...),
	 * 		which could otherwise be relayed to other players' terminals as
	 * 		escape sequences, and invisible format characters (bidi overrides,
	 * 		zero-width spaces) that can disguise text. Tabs become spaces.
	 *---------------------------------------------------------------------*/
	public static String sanitizeInput(String s) {

		if(s == null) {
			return null;
		}

		StringBuilder sb = new StringBuilder(s.length());

		s.codePoints().forEach(cp -> {
			if(cp == '\t') {
				sb.append(' ');
				return;
			}
			int type = Character.getType(cp);
			if(type == Character.CONTROL || type == Character.FORMAT || type == Character.LINE_SEPARATOR
					|| type == Character.PARAGRAPH_SEPARATOR || type == Character.PRIVATE_USE
					|| type == Character.SURROGATE || type == Character.UNASSIGNED) {
				return;
			}
			sb.appendCodePoint(cp);
		});
		return sb.toString();
	}

	/*---------------------------------------------------------------------
	 * cap(s) - Capitalize first letter
	 *---------------------------------------------------------------------*/
	public static String cap(String s) {

		if(s == null || s.isEmpty()) {
			return s;
		}
		return s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
	}

	/*---------------------------------------------------------------------
	 * matches(query, name, keywords) - Every word of the query must be the
	 * 		start of some word in the name or keywords. "rusty dag" matches
	 * 		"a rusty dagger".
	 *---------------------------------------------------------------------*/
	public static boolean matches(String query, String name, String keywords) {

		if(query == null || query.isBlank()) {
			return false;
		}

		String q = query.toLowerCase(Locale.ROOT).strip();

		if(name.equalsIgnoreCase(q)) {
			return true;
		}

		String[] words = (name + " " + (keywords == null ? "" : keywords)).toLowerCase(Locale.ROOT).split("[^a-z0-9'-]+");

		for(String qWord : q.split("\\s+")) {

			boolean found = false;

			for(String w : words) {
				if(!w.isEmpty() && w.startsWith(qWord)) {
					found = true;
					break;
				}
			}
			if(!found) {
				return false;
			}
		}
		return true;
	}

	/*---------------------------------------------------------------------
	 * wrap(text, width) - Word wrap, ignoring {x} color tokens in widths
	 *---------------------------------------------------------------------*/
	public static String wrap(String text, int width) {

		StringBuilder out = new StringBuilder();
		int col = 0;

		for(String word : text.split(" ")) {

			if(word.isEmpty()) {
				continue;
			}

			int len = visibleLength(word);

			if(col > 0 && col + 1 + len > width) {
				out.append('\n');
				col = 0;
			}
			else if(col > 0) {
				out.append(' ');
				col++;
			}
			out.append(word);
			col += len;
		}
		return out.toString();
	}

	public static String wrap(String text) {

		return wrap(text, WIDTH);
	}

	private static int visibleLength(String s) {

		return s.replaceAll("\\{[a-zA-Z]\\}", "").length();
	}

	/*---------------------------------------------------------------------
	 * joinList(items) - "a, b and c"
	 *---------------------------------------------------------------------*/
	public static String joinList(List<String> items) {

		if(items.isEmpty()) {
			return "";
		}
		if(items.size() == 1) {
			return items.get(0);
		}
		return String.join(", ", items.subList(0, items.size() - 1)) + " and " + items.get(items.size() - 1);
	}

	/*---------------------------------------------------------------------
	 * groupCounts(names) - ["a potion","a potion","a key"] ->
	 * 		["a potion (x2)", "a key"]
	 *---------------------------------------------------------------------*/
	public static List<String> groupCounts(List<String> names) {

		Map<String,Integer> counts = new LinkedHashMap<String,Integer>();

		for(String n : names) {
			counts.merge(n, 1, Integer::sum);
		}

		List<String> out = new ArrayList<String>();

		for(Map.Entry<String,Integer> e : counts.entrySet()) {
			out.add(e.getValue() > 1 ? e.getKey() + " (x" + e.getValue() + ")" : e.getKey());
		}
		return out;
	}
}
