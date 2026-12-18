package rekkt.persistence;

/**
 * 
 * @author nlgatewood
 * @Description One quest in a player's journal: in progress (with a kill
 * 				count) or finished
 *
 */

public record QuestState(String questId, boolean done, int progress) {}
