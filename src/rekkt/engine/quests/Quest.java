package rekkt.engine.quests;

/**
 *
 * @author nlgatewood
 * @Description A task offered by an NPC, defined in quests.xml. Each quest has
 * 				one objective: kill a number of one kind of creature, or bring
 * 				a number of one kind of item.
 *
 */

public record Quest(
		String id,
		String name,
		String giverId,
		String summary,
		String offerText,
		String doneText,
		int minLevel,
		String requiresId,
		Objective objective,
		String targetId,
		int count,
		int rewardXp,
		int rewardGold,
		String rewardItemId) {

	public enum Objective { KILL, COLLECT }

	public boolean isKill() {

		return objective == Objective.KILL;
	}

	public boolean isCollect() {

		return objective == Objective.COLLECT;
	}
}
