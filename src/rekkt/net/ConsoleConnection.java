package rekkt.net;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * 
 * @author nlgatewood
 * @Description Play locally in this terminal (single player, no network)
 *
 */

public class ConsoleConnection extends Connection {
	
	private final BufferedReader reader = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
	
	@Override
	public String readLine() throws IOException {
		
		return reader.readLine();
	}
	
	@Override
	protected synchronized void writeRaw(String text) {
		
		System.out.print(text.replace("\r\n", "\n"));
		System.out.flush();
	}
	
	@Override
	public void close() {
	}
	
	@Override
	public String getRemoteAddress() {

		return "console";
	}

	@Override
	public String getRemoteHost() {

		return "console";
	}
}
