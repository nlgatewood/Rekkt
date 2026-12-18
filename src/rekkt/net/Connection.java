package rekkt.net;

import java.io.IOException;

import rekkt.engine.util.Ansi;

/**
 * 
 * @author nlgatewood
 * @Description A player's link to the game: a telnet socket or the local console
 *
 */

public abstract class Connection {
	
	private volatile boolean color = true;
	
	/*---------------------------------------------------------------------
	 * send(text) - Render color tokens and write. Never blocks the game.
	 *---------------------------------------------------------------------*/
	public void send(String text) {
		
		String rendered = Ansi.render(text, color).replace("\r\n", "\n").replace("\n", "\r\n");
		writeRaw(rendered);
	}
	
	/*---------------------------------------------------------------------
	 * readLine() - Next line typed by the player, or null on disconnect
	 *---------------------------------------------------------------------*/
	public abstract String readLine() throws IOException;
	
	protected abstract void writeRaw(String text);
	
	public abstract void close();
	
	public abstract String getRemoteAddress();

	/*---------------------------------------------------------------------
	 * getRemoteHost() - Client IP address only (for rate limiting)
	 *---------------------------------------------------------------------*/
	public abstract String getRemoteHost();

	/*---------------------------------------------------------------------
	 * setReadTimeout(ms) - How long readLine() may wait before giving up
	 *---------------------------------------------------------------------*/
	public void setReadTimeout(int ms) {
	}
	
	/*---------------------------------------------------------------------
	 * setEcho(on) - Hide typed characters (passwords). Telnet only.
	 *---------------------------------------------------------------------*/
	public void setEcho(boolean on) {
	}
	
	/*---------------------------------------------------------------------
	 * wantsStatus() / sendStatus(json) - Side-panel data (HP, group,
	 * 		minimap) for clients that can show it. Web client only.
	 *---------------------------------------------------------------------*/
	public boolean wantsStatus() {
		
		return false;
	}
	
	public void sendStatus(String json) {
	}
	
	public void setColor(boolean color) {
		
		this.color = color;
	}
}
