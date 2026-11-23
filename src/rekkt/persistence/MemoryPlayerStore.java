package rekkt.persistence;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 
 * @author nlgatewood
 * @Description Keeps characters in memory only (local play / no database)
 *
 */

public class MemoryPlayerStore implements PlayerStore {
	
	private final Map<String,PlayerRecord> records = new ConcurrentHashMap<String,PlayerRecord>();
	private final AtomicInteger nextId = new AtomicInteger(1);
	
	@Override
	public PlayerRecord load(String name) {
		
		return records.get(name.toLowerCase(Locale.ROOT));
	}
	
	@Override
	public PlayerRecord create(PlayerRecord record) {
		
		PlayerRecord withId = record.withId(nextId.getAndIncrement());
		return records.putIfAbsent(record.name().toLowerCase(Locale.ROOT), withId) == null ? withId : null;
	}
	
	@Override
	public void save(PlayerRecord record) {
		
		records.put(record.name().toLowerCase(Locale.ROOT), record);
	}
}
