package rekkt.engine.session;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

/**
 *
 * @author nlgatewood
 * @Description Slows down password guessing and character spam.
 *
 * 		- Per IP:      too many failed logins in the window -> that IP can't log in
 * 		               until the window passes.
 * 		- Per account: each recent failure adds delay before the next attempt
 * 		               (a hard lock would let anyone lock a player out of their
 * 		               own character just by guessing wrong).
 * 		- New characters per IP are capped per hour.
 *
 */

public class LoginLimiter {

	private static final long WINDOW_MS = 15 * 60 * 1000L;
	private static final int MAX_IP_FAILURES = 10;
	private static final long CREATE_WINDOW_MS = 60 * 60 * 1000L;
	private static final int MAX_CREATES_PER_IP = 3;
	private static final long BASE_DELAY_MS = 1500;
	private static final long MAX_DELAY_MS = 10_000;

	private final Map<String,Deque<Long>> ipFailures = new HashMap<String,Deque<Long>>();
	private final Map<String,Deque<Long>> accountFailures = new HashMap<String,Deque<Long>>();
	private final Map<String,Deque<Long>> ipCreates = new HashMap<String,Deque<Long>>();

	/*---------------------------------------------------------------------
	 * isIpBlocked(ip) - Too many recent failed logins from this address?
	 *---------------------------------------------------------------------*/
	public synchronized boolean isIpBlocked(String ip) {

		return recent(ipFailures, ip, WINDOW_MS) >= MAX_IP_FAILURES;
	}

	/*---------------------------------------------------------------------
	 * recordFailure(ip, account) - A wrong password. Returns how long the
	 * 		session should pause before allowing another attempt.
	 *---------------------------------------------------------------------*/
	public synchronized long recordFailure(String ip, String account) {

		long now = System.currentTimeMillis();
		String acct = account.toLowerCase(Locale.ROOT);

		add(ipFailures, ip, now);
		add(accountFailures, acct, now);

		int fails = recent(accountFailures, acct, WINDOW_MS);
		return Math.min(MAX_DELAY_MS, BASE_DELAY_MS * fails);
	}

	/*---------------------------------------------------------------------
	 * recordSuccess(account) - Correct password clears the account's delay.
	 * 		(IP failures are kept, so logging into your own character can't
	 * 		be used to reset an IP that is guessing others' passwords.)
	 *---------------------------------------------------------------------*/
	public synchronized void recordSuccess(String account) {

		accountFailures.remove(account.toLowerCase(Locale.ROOT));
	}

	/*---------------------------------------------------------------------
	 * tryCreate(ip) - May this address create another character? Counts it.
	 *---------------------------------------------------------------------*/
	public synchronized boolean tryCreate(String ip) {

		if(recent(ipCreates, ip, CREATE_WINDOW_MS) >= MAX_CREATES_PER_IP) {
			return false;
		}
		add(ipCreates, ip, System.currentTimeMillis());
		return true;
	}

	private static void add(Map<String,Deque<Long>> map, String key, long now) {

		map.computeIfAbsent(key, k -> new ArrayDeque<Long>()).addLast(now);
		prune(map, now);
	}

	private static int recent(Map<String,Deque<Long>> map, String key, long window) {

		Deque<Long> times = map.get(key);
		if(times == null) {
			return 0;
		}
		long cutoff = System.currentTimeMillis() - window;
		while(!times.isEmpty() && times.peekFirst() < cutoff) {
			times.pollFirst();
		}
		if(times.isEmpty()) {
			map.remove(key);
			return 0;
		}
		return times.size();
	}

	/** Drop expired entries so the maps can't grow without bound. */
	private static void prune(Map<String,Deque<Long>> map, long now) {

		long cutoff = now - Math.max(WINDOW_MS, CREATE_WINDOW_MS);
		Iterator<Map.Entry<String,Deque<Long>>> it = map.entrySet().iterator();

		while(it.hasNext()) {
			Deque<Long> times = it.next().getValue();
			while(!times.isEmpty() && times.peekFirst() < cutoff) {
				times.pollFirst();
			}
			if(times.isEmpty()) {
				it.remove();
			}
		}
	}
}
