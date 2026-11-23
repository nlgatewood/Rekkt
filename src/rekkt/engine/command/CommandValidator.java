package rekkt.engine.command;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;

import org.w3c.dom.Element;

import rekkt.engine.util.XmlUtil;

/**
 * 
 * @author nlgatewood
 * @Description Valid commands and aliases, loaded from
 * 				lib/command/ValidCommands.xml and ValidCommandAliases.xml
 *
 */

public class CommandValidator {

	private Set<String> validCommands;
	private HashMap<String,String> validCommandAliases;
	
	/*---------------------------------------------------------------------
	 * CONSTRUCTOR
	 *---------------------------------------------------------------------*/
	public CommandValidator() {
		
		validCommands = new HashSet<String>();
		validCommandAliases = new HashMap<String,String>();
		loadValidCommands();
		loadCommandAliases();
	}
	
	/*---------------------------------------------------------------------
	 * validateCommand(commandWord) - Compare commands with valid commands
	 *---------------------------------------------------------------------*/
	public boolean validateCommand(String commandWord) {
		
		return validCommands.contains(commandWord);
	}
	
	/*---------------------------------------------------------------------
	 * getCommandAlias(commandWord) - "n" -> "north"; unknown words unchanged
	 *---------------------------------------------------------------------*/
	public String getCommandAlias(String commandWord) {
		
		return validCommandAliases.getOrDefault(commandWord, commandWord);
	}
	
	/*---------------------------------------------------------------------
	 * loadValidCommands() - Loads the set with valid commands 
	 *---------------------------------------------------------------------*/
	private void loadValidCommands() {
				
		Element root = XmlUtil.load("/rekkt/lib/command/ValidCommands.xml");
		
		for(Element e : XmlUtil.children(root, "command")) {
			validCommands.add(XmlUtil.text(e, "value", ""));
		}
	}
	
	/*---------------------------------------------------------------------
	 * loadCommandAliases() - Loads alias -> command map
	 *---------------------------------------------------------------------*/
	private void loadCommandAliases() {
		
		Element root = XmlUtil.load("/rekkt/lib/command/ValidCommandAliases.xml");
		
		for(Element e : XmlUtil.children(root, "command")) {
			
			String command = XmlUtil.text(e, "value", "");
			
			//An entry may list several <alias> tags
			for(Element alias : XmlUtil.children(e, "alias")) {
				validCommandAliases.put(alias.getTextContent().strip(), command);
			}
		}
	}
}
