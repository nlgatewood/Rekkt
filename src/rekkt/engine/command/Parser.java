package rekkt.engine.command;

import java.util.ArrayList;
import java.util.Locale;

/**
 * 
 * @author nlgatewood
 * @Description Turns a line of player input into a Command
 *
 */

public class Parser {
	
	private CommandValidator commandValidator;

	/*---------------------------------------------------------------------
	 * CONSTRUCTOR
	 *---------------------------------------------------------------------*/
	public Parser() {
		
		commandValidator = new CommandValidator();
	}
	
	/*---------------------------------------------------------------------
	 * createCommand(inputLine) - Build a command object from a line of input.
	 * 		Returns null for a blank line.
	 *---------------------------------------------------------------------*/
	public Command createCommand(String inputLine) {
		
		if(inputLine == null) {
			return null;
		}
		
		String input = inputLine.strip();
		
		if(input.isEmpty()) {
			return null;
		}
		
		//Shortcuts:  'hello  ->  say hello      :waves  ->  emote waves
		if(input.charAt(0) == '\'' || input.charAt(0) == '"') {
			input = "say " + input.substring(1);
		}
		else if(input.charAt(0) == ':') {
			input = "emote " + input.substring(1);
		}
		
		String[] parts = input.split("\\s+", 2);
		String commandWord = commandValidator.getCommandAlias(parts[0].toLowerCase(Locale.ROOT));
		String rawArgs = parts.length > 1 ? parts[1].strip() : "";
		ArrayList<String> secondWords = new ArrayList<String>();
		
		for(String w : rawArgs.toLowerCase(Locale.ROOT).split("\\s+")) {
			if(!w.isEmpty()) {
				secondWords.add(w);
			}
		}
		
		Command command = new Command(commandWord, secondWords, rawArgs);
		command.setIsValid(commandValidator.validateCommand(commandWord));
		
		return command;
	}
	
	public CommandValidator getValidator() {
		
		return commandValidator;
	}
}
