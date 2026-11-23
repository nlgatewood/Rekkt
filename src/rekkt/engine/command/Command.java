package rekkt.engine.command;

import java.util.ArrayList;

/**
 * 
 * @author nlgatewood
 *
 */

public class Command {

	private String commandWord;
	private ArrayList<String> nextCommandWords;
	private String rawArgs;
	private boolean isValid;
	
	/*---------------------------------------------------------------------
	 * CONSTRUCTOR
	 * 	commandWord      - first word, lowercased and alias-resolved
	 * 	nextCommandWords - remaining words, lowercased
	 * 	rawArgs          - remaining text exactly as typed (for 'say' etc.)
	 *---------------------------------------------------------------------*/
	public Command(String commandWord, ArrayList<String> nextCommandWords, String rawArgs) {
		
		this.commandWord = commandWord;
		this.nextCommandWords = nextCommandWords;
		this.rawArgs = rawArgs;
	}
	
	/*---------------------------------------------------------------------
	 * getCommandWord() - Return commandWord
	 *---------------------------------------------------------------------*/
	public String getCommandWord() {
		
		return commandWord;
	}
	
	/*---------------------------------------------------------------------
	 * getNextCommandWords() - Return all words after the command
	 *---------------------------------------------------------------------*/
	public ArrayList<String> getNextCommandWords() {
		
		return nextCommandWords;
	}
	
	/*---------------------------------------------------------------------
	 * getNextCommandWord() - Return word at pos (0 = word after command)
	 *---------------------------------------------------------------------*/
	public String getNextCommandWord(int pos) {
		
		String nextCommand = null;

		if(nextCommandWords.size() >= pos+1) {
			
			nextCommand = nextCommandWords.get(pos);
		}
		
		return nextCommand;
	}
	
	/*---------------------------------------------------------------------
	 * getRawArgs() - Everything after the command word, original case
	 *---------------------------------------------------------------------*/
	public String getRawArgs() {
		
		return rawArgs;
	}
	
	/*---------------------------------------------------------------------
	 * getIsValid() - Is this a valid command
	 *---------------------------------------------------------------------*/
	public boolean getIsValid() {
		
		return isValid;
	}
	
	/*---------------------------------------------------------------------
	 * setIsValid() - Sets the 'isValid' class variable
	 *---------------------------------------------------------------------*/
	public void setIsValid(boolean validFlag) {
		
		isValid = validFlag;
	}
}
