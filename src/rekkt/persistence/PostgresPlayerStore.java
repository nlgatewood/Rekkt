package rekkt.persistence;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import rekkt.engine.util.Log;

/**
 * 
 * @author nlgatewood
 * @Description Saves characters in PostgreSQL (database "rekkt").
 * 				Creates its tables on first run.
 *
 */

public class PostgresPlayerStore implements PlayerStore {
	
	private static final String[] SCHEMA = {
		"CREATE TABLE IF NOT EXISTS players ("
			+ " id SERIAL PRIMARY KEY,"
			+ " name VARCHAR(16) NOT NULL,"
			+ " name_key VARCHAR(16) NOT NULL UNIQUE,"
			+ " password_hash TEXT NOT NULL,"
			+ " room_id VARCHAR(32) NOT NULL,"
			+ " level INT NOT NULL DEFAULT 1,"
			+ " xp INT NOT NULL DEFAULT 0,"
			+ " hp INT NOT NULL,"
			+ " max_hp INT NOT NULL,"
			+ " gold INT NOT NULL DEFAULT 0,"
			+ " wielded_item VARCHAR(32),"
			+ " color BOOLEAN NOT NULL DEFAULT TRUE,"
			+ " created_at TIMESTAMPTZ NOT NULL DEFAULT now(),"
			+ " last_seen TIMESTAMPTZ NOT NULL DEFAULT now())",
		"CREATE TABLE IF NOT EXISTS player_items ("
			+ " player_id INT NOT NULL REFERENCES players(id) ON DELETE CASCADE,"
			+ " slot INT NOT NULL,"
			+ " item_id VARCHAR(32) NOT NULL,"
			+ " PRIMARY KEY (player_id, slot))",
		"ALTER TABLE players ADD COLUMN IF NOT EXISTS worn_items TEXT NOT NULL DEFAULT ''",
		"CREATE TABLE IF NOT EXISTS player_quests ("
			+ " player_id INT NOT NULL REFERENCES players(id) ON DELETE CASCADE,"
			+ " quest_id VARCHAR(32) NOT NULL,"
			+ " done BOOLEAN NOT NULL DEFAULT FALSE,"
			+ " progress INT NOT NULL DEFAULT 0,"
			+ " PRIMARY KEY (player_id, quest_id))"
	};
	
	private final String url;
	private final String user;
	private final String password;
	private Connection conn;
	
	/*---------------------------------------------------------------------
	 * CONSTRUCTOR - Connects and creates tables. Throws if unreachable.
	 *---------------------------------------------------------------------*/
	public PostgresPlayerStore(String url, String user, String password) throws StoreException {
		
		this.url = url;
		this.user = user;
		this.password = password;
		
		try {
			try(Statement st = connection().createStatement()) {
				for(String sql : SCHEMA) {
					st.execute(sql);
				}
			}
			Log.info("Connected to PostgreSQL at " + url);
		}
		catch(SQLException e) {
			throw new StoreException("Could not initialise database " + url + ": " + e.getMessage(), e);
		}
	}
	
	/*---------------------------------------------------------------------
	 * connection() - Reconnects if the connection dropped
	 *---------------------------------------------------------------------*/
	private Connection connection() throws SQLException {
		
		if(conn == null || !conn.isValid(2)) {
			if(conn != null) {
				try { conn.close(); } catch(SQLException ignored) {}
			}
			conn = DriverManager.getConnection(url, user, password);
			conn.setAutoCommit(true);
		}
		return conn;
	}
	
	@Override
	public synchronized PlayerRecord load(String name) throws StoreException {
		
		try {
			Connection c = connection();
			PlayerRecord rec;
			
			try(PreparedStatement ps = c.prepareStatement(
					"SELECT id, name, password_hash, room_id, level, xp, hp, max_hp, gold, wielded_item, color, worn_items FROM players WHERE name_key = ?")) {
				
				ps.setString(1, name.toLowerCase(Locale.ROOT));
				
				try(ResultSet rs = ps.executeQuery()) {
					if(!rs.next()) {
						return null;
					}
					rec = new PlayerRecord(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5),
							rs.getInt(6), rs.getInt(7), rs.getInt(8), rs.getInt(9), rs.getString(10), List.of(), rs.getBoolean(11),
							splitIds(rs.getString(12)), List.of());
				}
			}
			
			List<String> items = new ArrayList<String>();
			
			try(PreparedStatement ps = c.prepareStatement("SELECT item_id FROM player_items WHERE player_id = ? ORDER BY slot")) {
				ps.setInt(1, rec.id());
				try(ResultSet rs = ps.executeQuery()) {
					while(rs.next()) {
						items.add(rs.getString(1));
					}
				}
			}
			
			List<QuestState> quests = new ArrayList<QuestState>();
			
			try(PreparedStatement ps = c.prepareStatement("SELECT quest_id, done, progress FROM player_quests WHERE player_id = ? ORDER BY quest_id")) {
				ps.setInt(1, rec.id());
				try(ResultSet rs = ps.executeQuery()) {
					while(rs.next()) {
						quests.add(new QuestState(rs.getString(1), rs.getBoolean(2), rs.getInt(3)));
					}
				}
			}
			
			return new PlayerRecord(rec.id(), rec.name(), rec.passwordHash(), rec.roomId(), rec.level(), rec.xp(), rec.hp(),
					rec.maxHp(), rec.gold(), rec.wieldedItemId(), items, rec.color(), rec.wornItemIds(), quests);
		}
		catch(SQLException e) {
			throw new StoreException("Failed to load " + name, e);
		}
	}
	
	@Override
	public synchronized PlayerRecord create(PlayerRecord r) throws StoreException {
		
		try {
			Connection c = connection();
			c.setAutoCommit(false);
			
			try {
				int id;
				
				try(PreparedStatement ps = c.prepareStatement(
						"INSERT INTO players (name, name_key, password_hash, room_id, level, xp, hp, max_hp, gold, wielded_item, color, worn_items)"
						+ " VALUES (?,?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT (name_key) DO NOTHING RETURNING id")) {
					
					ps.setString(1, r.name());
					ps.setString(2, r.name().toLowerCase(Locale.ROOT));
					ps.setString(3, r.passwordHash());
					ps.setString(4, r.roomId());
					ps.setInt(5, r.level());
					ps.setInt(6, r.xp());
					ps.setInt(7, r.hp());
					ps.setInt(8, r.maxHp());
					ps.setInt(9, r.gold());
					ps.setString(10, r.wieldedItemId());
					ps.setBoolean(11, r.color());
					ps.setString(12, String.join(",", r.wornItemIds()));
					
					try(ResultSet rs = ps.executeQuery()) {
						if(!rs.next()) {
							c.rollback();
							return null;	//name taken
						}
						id = rs.getInt(1);
					}
				}
				
				writeItems(c, id, r.itemIds());
				writeQuests(c, id, r.quests());
				c.commit();
				return r.withId(id);
			}
			catch(SQLException e) {
				c.rollback();
				throw e;
			}
			finally {
				c.setAutoCommit(true);
			}
		}
		catch(SQLException e) {
			throw new StoreException("Failed to create " + r.name(), e);
		}
	}
	
	@Override
	public synchronized void save(PlayerRecord r) throws StoreException {
		
		try {
			Connection c = connection();
			c.setAutoCommit(false);
			
			try {
				try(PreparedStatement ps = c.prepareStatement(
						"UPDATE players SET room_id=?, level=?, xp=?, hp=?, max_hp=?, gold=?, wielded_item=?, color=?, worn_items=?, last_seen=now() WHERE id=?")) {
					
					ps.setString(1, r.roomId());
					ps.setInt(2, r.level());
					ps.setInt(3, r.xp());
					ps.setInt(4, r.hp());
					ps.setInt(5, r.maxHp());
					ps.setInt(6, r.gold());
					ps.setString(7, r.wieldedItemId());
					ps.setBoolean(8, r.color());
					ps.setString(9, String.join(",", r.wornItemIds()));
					ps.setInt(10, r.id());
					ps.executeUpdate();
				}
				
				try(PreparedStatement ps = c.prepareStatement("DELETE FROM player_items WHERE player_id = ?")) {
					ps.setInt(1, r.id());
					ps.executeUpdate();
				}
				
				writeItems(c, r.id(), r.itemIds());
				
				try(PreparedStatement ps = c.prepareStatement("DELETE FROM player_quests WHERE player_id = ?")) {
					ps.setInt(1, r.id());
					ps.executeUpdate();
				}
				
				writeQuests(c, r.id(), r.quests());
				c.commit();
			}
			catch(SQLException e) {
				c.rollback();
				throw e;
			}
			finally {
				c.setAutoCommit(true);
			}
		}
		catch(SQLException e) {
			throw new StoreException("Failed to save " + r.name(), e);
		}
	}
	
	private static void writeItems(Connection c, int playerId, List<String> itemIds) throws SQLException {
		
		if(itemIds.isEmpty()) {
			return;
		}
		
		try(PreparedStatement ps = c.prepareStatement("INSERT INTO player_items (player_id, slot, item_id) VALUES (?,?,?)")) {
			for(int i = 0; i < itemIds.size(); i++) {
				ps.setInt(1, playerId);
				ps.setInt(2, i);
				ps.setString(3, itemIds.get(i));
				ps.addBatch();
			}
			ps.executeBatch();
		}
	}
	
	private static void writeQuests(Connection c, int playerId, List<QuestState> quests) throws SQLException {
		
		if(quests.isEmpty()) {
			return;
		}
		
		try(PreparedStatement ps = c.prepareStatement("INSERT INTO player_quests (player_id, quest_id, done, progress) VALUES (?,?,?,?)")) {
			for(QuestState q : quests) {
				ps.setInt(1, playerId);
				ps.setString(2, q.questId());
				ps.setBoolean(3, q.done());
				ps.setInt(4, q.progress());
				ps.addBatch();
			}
			ps.executeBatch();
		}
	}
	
	private static List<String> splitIds(String s) {
		
		List<String> out = new ArrayList<String>();
		if(s != null) {
			for(String id : s.split(",")) {
				if(!id.isBlank()) {
					out.add(id.strip());
				}
			}
		}
		return out;
	}
	
	@Override
	public synchronized void close() {
		
		if(conn != null) {
			try { conn.close(); } catch(SQLException ignored) {}
		}
	}
}
