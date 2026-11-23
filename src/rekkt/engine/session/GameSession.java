package rekkt.engine.session;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.regex.Pattern;

import rekkt.engine.GameEngine;
import rekkt.engine.characters.Player;
import rekkt.engine.util.Log;
import rekkt.engine.util.Password;
import rekkt.net.Connection;
import rekkt.persistence.PlayerRecord;
import rekkt.persistence.StoreException;

/**
 *
 * @author nlgatewood
 * @Description One player's session: login / character creation, then the
 * 				read-command loop. Runs on its own thread per connection.
 *
 */

public class GameSession implements Runnable {

	private static final Pattern NAME = Pattern.compile("[A-Za-z]{3,16}");
	private static final Set<String> RESERVED = Set.of("all", "self", "me", "room", "inventory", "someone", "admin", "god", "new", "quit");
	private static final int MAX_PASSWORD_TRIES = 3;
	private static final int MAX_NAME_TRIES = 5;
	private static final long LOGIN_TIMEOUT_MS = 2 * 60 * 1000L;		//whole login must finish within this
	private static final int PLAY_IDLE_TIMEOUT_MS = 30 * 60 * 1000;
	private static final String BANNER = loadBanner();

	/** Password hashing is deliberately slow; cap how many run at once so floods can't pin the CPU. */
	private static final Semaphore HASH_PERMITS = new Semaphore(2, true);

	private final Connection conn;
	private final GameEngine engine;
	private final LoginLimiter limiter;
	private long loginDeadline;

	/*---------------------------------------------------------------------
	 * CONSTRUCTOR
	 *---------------------------------------------------------------------*/
	public GameSession(Connection conn, GameEngine engine) {

		this.conn = conn;
		this.engine = engine;
		this.limiter = engine.getLoginLimiter();
	}

	/*---------------------------------------------------------------------
	 * run() - Begin game
	 *---------------------------------------------------------------------*/
	@Override
	public void run() {

		Player player = null;
		boolean voluntary = false;

		try {
			conn.send(BANNER);
			loginDeadline = System.currentTimeMillis() + LOGIN_TIMEOUT_MS;
			player = login();

			if(player == null) {
				return;
			}

			conn.setReadTimeout(PLAY_IDLE_TIMEOUT_MS);

			String line;
			while((line = conn.readLine()) != null) {
				if(!engine.execute(player, conn, line)) {
					voluntary = true;
					break;
				}
			}
		}
		catch(IOException e) {
			//connection dropped
		}
		catch(RuntimeException e) {
			Log.error("Session crashed for " + conn.getRemoteAddress(), e);
		}
		finally {
			if(player != null) {
				engine.leaveWorld(player, conn, voluntary);
			}
			conn.close();
		}
	}

	/*---------------------------------------------------------------------
	 * login() - Ask for a name; log in or create a character.
	 * 		Returns null if the player gave up, timed out or disconnected.
	 *---------------------------------------------------------------------*/
	private Player login() throws IOException {

		String ip = conn.getRemoteHost();

		if(limiter.isIpBlocked(ip)) {
			Log.warn("Refused login from blocked address " + ip);
			conn.send("{R}Too many failed login attempts from your address. Please try again later.{x}\n");
			return null;
		}

		for(int attempt = 0; attempt < MAX_NAME_TRIES; attempt++) {

			conn.send("\nBy what name are you known, adventurer? ");
			String input = readLoginLine();

			if(input == null) {
				return null;
			}

			input = input.strip();

			if(input.isEmpty()) {
				attempt--;		//bounded by the login deadline
				continue;
			}
			if(!NAME.matcher(input).matches() || RESERVED.contains(input.toLowerCase(Locale.ROOT))) {
				conn.send("Names must be 3-16 letters with no spaces, numbers or symbols.\n");
				continue;
			}

			String name = input.substring(0, 1).toUpperCase(Locale.ROOT) + input.substring(1).toLowerCase(Locale.ROOT);
			PlayerRecord existing;

			try {
				existing = engine.getStore().load(name);
			}
			catch(StoreException e) {
				Log.error("Login lookup failed", e);
				conn.send("{R}The realm's archives are unavailable right now. Please try again later.{x}\n");
				return null;
			}

			//Returning player
			if(existing != null) {
				return loginExisting(existing, ip);
			}

			//New player
			conn.send("There is no adventurer named " + name + ". Create a new character? (y/n) ");
			String yn = readLoginLine();

			if(yn == null) {
				return null;
			}
			if(!yn.strip().toLowerCase(Locale.ROOT).startsWith("y")) {
				continue;
			}

			Player created = createCharacter(name, ip);
			if(created != null) {
				return created;
			}
			//else: disconnected/timed out (next read returns null) or name was taken; ask again
		}

		conn.send("Farewell, traveller.\n");
		return null;
	}

	private Player loginExisting(PlayerRecord rec, String ip) throws IOException {

		for(int i = 0; i < MAX_PASSWORD_TRIES; i++) {

			if(limiter.isIpBlocked(ip)) {
				conn.send("{R}Too many failed login attempts from your address. Please try again later.{x}\n");
				return null;
			}

			String pw = readPassword("Password: ");

			if(pw == null) {
				return null;
			}
			if(verify(pw, rec.passwordHash())) {
				limiter.recordSuccess(rec.name());
				return engine.enterWorld(rec, conn, false);
			}

			long delay = limiter.recordFailure(ip, rec.name());
			Log.warn("Bad password for " + rec.name() + " from " + ip);
			sleep(delay);
			conn.send("{R}Incorrect password.{x}\n");
		}

		conn.send("Too many failed attempts. Goodbye.\n");
		return null;
	}

	private Player createCharacter(String name, String ip) throws IOException {

		while(true) {

			String pw = readPassword("Choose a password (5+ characters): ");
			if(pw == null) {
				return null;
			}
			if(pw.length() < 5 || pw.length() > 64) {
				conn.send("Passwords must be between 5 and 64 characters.\n");
				continue;
			}

			String confirm = readPassword("Confirm password: ");
			if(confirm == null) {
				return null;
			}
			if(!pw.equals(confirm)) {
				conn.send("Those passwords don't match. Let's try again.\n");
				continue;
			}

			if(!limiter.tryCreate(ip)) {
				Log.warn("Character creation limit reached for " + ip);
				conn.send("{R}Too many new characters have been created from your address recently. Please try again later.{x}\n");
				return null;
			}

			String hash = hash(pw);
			if(hash == null) {
				return null;
			}

			try {
				PlayerRecord rec = engine.getStore().create(engine.newRecord(name, hash));

				if(rec == null) {
					conn.send("Someone just claimed the name " + name + "! Please choose another.\n");
					return null;
				}
				Log.info("New character created: " + name + " from " + ip);
				conn.send("\n{G}" + name + " the adventurer is born!{x}\n\n");
				return engine.enterWorld(rec, conn, true);
			}
			catch(StoreException e) {
				Log.error("Character creation failed", e);
				conn.send("{R}The realm's archives are unavailable right now. Please try again later.{x}\n");
				return null;
			}
		}
	}

	/*---------------------------------------------------------------------
	 * readLoginLine() - Read a line, but never past the login deadline.
	 * 		Stops slow connections from holding a slot at the login prompt.
	 *---------------------------------------------------------------------*/
	private String readLoginLine() throws IOException {

		long remaining = loginDeadline - System.currentTimeMillis();

		if(remaining <= 0) {
			conn.send("\nLogin timed out. Goodbye.\n");
			return null;
		}
		conn.setReadTimeout((int) Math.min(Integer.MAX_VALUE, remaining));
		return conn.readLine();
	}

	/*---------------------------------------------------------------------
	 * readPassword(prompt) - Read a line with echo turned off
	 *---------------------------------------------------------------------*/
	private String readPassword(String prompt) throws IOException {

		conn.send(prompt);
		conn.setEcho(false);

		try {
			return readLoginLine();
		}
		finally {
			conn.setEcho(true);
			conn.send("\n");
		}
	}

	/*---------------------------------------------------------------------
	 * verify() / hash() - PBKDF2, limited to a couple at a time
	 *---------------------------------------------------------------------*/
	private static boolean verify(String pw, String storedHash) {

		try {
			HASH_PERMITS.acquire();
		}
		catch(InterruptedException e) {
			Thread.currentThread().interrupt();
			return false;
		}
		try {
			return Password.verify(pw, storedHash);
		}
		finally {
			HASH_PERMITS.release();
		}
	}

	private static String hash(String pw) {

		try {
			HASH_PERMITS.acquire();
		}
		catch(InterruptedException e) {
			Thread.currentThread().interrupt();
			return null;
		}
		try {
			return Password.hash(pw);
		}
		finally {
			HASH_PERMITS.release();
		}
	}

	private static void sleep(long ms) {

		try {
			Thread.sleep(ms);
		}
		catch(InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private static String loadBanner() {

		try(InputStream in = GameSession.class.getResourceAsStream("/rekkt/lib/banner.txt")) {
			return in == null ? "Welcome to Rekkt!\n" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		catch(IOException e) {
			return "Welcome to Rekkt!\n";
		}
	}
}
