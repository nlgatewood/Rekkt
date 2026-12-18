package rekkt.engine;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * 
 * @author nlgatewood
 * @Description Settings from rekkt.properties (see rekkt.properties.example)
 *
 */

public final class Config {
	
	public final String bindAddress;
	public final int port;
	public final int maxConnections;
	public final int maxConnectionsPerAddress;
	public final boolean dbEnabled;
	public final String dbUrl;
	public final String dbUser;
	public final String dbPassword;
	public final boolean webEnabled;
	public final String webBindAddress;
	public final int webPort;
	public final boolean webTrustProxy;
	
	private Config(Properties p) {
		
		bindAddress = p.getProperty("server.bind", "0.0.0.0");
		port = Integer.parseInt(p.getProperty("server.port", "4040"));
		maxConnections = Integer.parseInt(p.getProperty("server.maxConnections", "50"));
		maxConnectionsPerAddress = Integer.parseInt(p.getProperty("server.maxConnectionsPerAddress", "5"));
		webEnabled = Boolean.parseBoolean(p.getProperty("web.enabled", "true"));
		webBindAddress = p.getProperty("web.bind", bindAddress);
		webPort = Integer.parseInt(p.getProperty("web.port", "4080"));
		webTrustProxy = Boolean.parseBoolean(p.getProperty("web.trustProxy", "false"));
		dbEnabled = Boolean.parseBoolean(p.getProperty("db.enabled", "false"));
		dbUrl = p.getProperty("db.url", "jdbc:postgresql://127.0.0.1:5432/rekkt");
		dbUser = p.getProperty("db.user", "rekkt");
		dbPassword = System.getenv().getOrDefault("REKKT_DB_PASSWORD", p.getProperty("db.password", ""));
	}
	
	/*---------------------------------------------------------------------
	 * load(path) - Read config; a missing file means all defaults
	 *---------------------------------------------------------------------*/
	public static Config load(Path path) throws IOException {
		
		Properties p = new Properties();
		
		if(Files.exists(path)) {
			try(Reader r = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
				p.load(r);
			}
		}
		return new Config(p);
	}
}
