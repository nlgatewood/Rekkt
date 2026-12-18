package rekkt.persistence;

import java.util.List;

/**
 * 
 * @author nlgatewood
 * @Description A saved character, as stored in the database
 *
 */

public record PlayerRecord(
		int id,
		String name,
		String passwordHash,
		String roomId,
		int level,
		int xp,
		int hp,
		int maxHp,
		int gold,
		String wieldedItemId,
		List<String> itemIds,
		boolean color,
		List<String> wornItemIds,
		List<QuestState> quests) {
	
	public PlayerRecord withId(int newId) {
		
		return new PlayerRecord(newId, name, passwordHash, roomId, level, xp, hp, maxHp, gold, wieldedItemId, itemIds, color,
				wornItemIds, quests);
	}
}
