package rekkt;

import java.nio.file.Path;

import rekkt.engine.Config;
import rekkt.engine.GameEngine;
import rekkt.engine.session.GameSession;
import rekkt.engine.util.Log;
import rekkt.net.ConsoleConnection;
import rekkt.net.GameServer;
import rekkt.net.TelnetConnection;
import rekkt.net.WebHandler;
import rekkt.persistence.MemoryPlayerStore;
import rekkt.persistence.PlayerStore;
import rekkt.persistence.PostgresPlayerStore;

/**
 * 
 * @author nlgatewood
 * @Description Entry point.
 * 
 * 		java rekkt.Main server [--config rekkt.properties]   multiplayer telnet server
 * 		java rekkt.Main local                                 single player in this terminal
 *
 */

public class Main {
	
	public static void main(String[] args) throws Exception {
		
		String mode = "server";
		Path configPath = Path.of("rekkt.properties");
		
		for(int i = 0; i < args.length; i++) {
			if(args[i].equals("--config") && i + 1 < args.length) {
				configPath = Path.of(args[++i]);
			}
			else {
				mode = args[i];
			}
		}
		
		if(mode.equals("local")) {
			runLocal();
		}
		else if(mode.equals("server")) {
			runServer(Config.load(configPath));
		}
		else {
			System.err.println("Usage: rekkt [server|local] [--config path]");
			System.exit(2);
		}
	}
	
	/*---------------------------------------------------------------------
	 * runServer() - Multiplayer over telnet, characters saved in Postgres
	 *---------------------------------------------------------------------*/
	private static void runServer(Config cfg) throws Exception {
		
		PlayerStore store;
		
		if(cfg.dbEnabled) {
			store = new PostgresPlayerStore(cfg.dbUrl, cfg.dbUser, cfg.dbPassword);
		}
		else {
			Log.warn("db.enabled=false: characters will NOT be saved between restarts");
			store = new MemoryPlayerStore();
		}
		
		GameEngine engine = new GameEngine(store);
		engine.start();
		Runtime.getRuntime().addShutdownHook(new Thread(engine::shutdown, "rekkt-shutdown"));
		
		GameServer server = new GameServer(cfg.maxConnections, cfg.maxConnectionsPerAddress);

		server.listen("Telnet", cfg.bindAddress, cfg.port,
				socket -> new GameSession(new TelnetConnection(socket), engine).run());

		if(cfg.webEnabled) {
			server.listen("Web client", cfg.webBindAddress, cfg.webPort, new WebHandler(engine, cfg.webTrustProxy));
		}
	}
	
	/*---------------------------------------------------------------------
	 * runLocal() - Single player in this terminal. Nothing is saved.
	 *---------------------------------------------------------------------*/
	private static void runLocal() {
		
		Log.setQuiet(true);
		GameEngine engine = new GameEngine(new MemoryPlayerStore());
		engine.start();
		new GameSession(new ConsoleConnection(), engine).run();
		System.exit(0);
	}
}
