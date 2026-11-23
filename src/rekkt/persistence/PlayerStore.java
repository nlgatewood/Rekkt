package rekkt.persistence;

/**
 * 
 * @author nlgatewood
 * @Description Where characters are saved
 *
 */

public interface PlayerStore {
	
	/** Load by name (case-insensitive). Null if no such character. */
	PlayerRecord load(String name) throws StoreException;
	
	/** Create a new character. Returns it with its id, or null if the name is taken. */
	PlayerRecord create(PlayerRecord record) throws StoreException;
	
	/** Save an existing character. */
	void save(PlayerRecord record) throws StoreException;
	
	default void close() {
	}
}
