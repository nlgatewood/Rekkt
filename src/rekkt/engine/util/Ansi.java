package rekkt.engine.util;

import java.util.HashMap;
import java.util.Map;

/**
 *
 * @author nlgatewood
 * @Description Translates color tokens like {r} {G} {x} into ANSI escapes
 * 				(or strips them when a player turns color off). Lowercase =
 * 				normal, uppercase = bright, {x} = reset, {{ = literal '{'.
 *
 */

public final class Ansi {

	private static final Map<Character,String> CODES = new HashMap<Character,String>();

	static {
		String letters = "krgybmcw";

		for(int i = 0; i < letters.length(); i++) {
			CODES.put(letters.charAt(i), "\u001b[0;3" + i + "m");
			CODES.put(Character.toUpperCase(letters.charAt(i)), "\u001b[1;3" + i + "m");
		}
		CODES.put('x', "\u001b[0m");
	}

	private Ansi() {}

	/*---------------------------------------------------------------------
	 * render(s, color) - Replace tokens with escapes, or strip them
	 *---------------------------------------------------------------------*/
	public static String render(String s, boolean color) {

		StringBuilder sb = new StringBuilder(s.length() + 16);

		for(int i = 0; i < s.length(); i++) {

			char c = s.charAt(i);

			if(c == '{' && i + 1 < s.length() && s.charAt(i + 1) == '{') {
				sb.append('{');
				i++;
				continue;
			}
			if(c == '{' && i + 2 < s.length() && s.charAt(i + 2) == '}') {

				String code = CODES.get(s.charAt(i + 1));

				if(code != null) {
					if(color) {
						sb.append(code);
					}
					i += 2;
					continue;
				}
			}
			sb.append(c);
		}
		return sb.toString();
	}

	/*---------------------------------------------------------------------
	 * escape(userText) - Make player-typed text safe from color injection
	 *---------------------------------------------------------------------*/
	public static String escape(String userText) {

		return userText.replace("{", "{{");
	}
}
