package rekkt.net;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

/**
 *
 * @author nlgatewood
 * @Description A telnet client. Strips telnet negotiation from input.
 *
 */

public class TelnetConnection extends SocketConnection {

	private static final int IAC = 255, DONT = 254, DO = 253, WONT = 252, WILL = 251, SB = 250, SE = 240, ECHO = 1;
	private static final int MAX_LINE = 512;

	private boolean lastWasCR;

	/*---------------------------------------------------------------------
	 * CONSTRUCTOR
	 *---------------------------------------------------------------------*/
	public TelnetConnection(Socket socket) throws IOException {

		super(socket, new BufferedInputStream(socket.getInputStream()));
	}

	@Override
	protected byte[] encode(String text) {

		return text.getBytes(StandardCharsets.UTF_8);
	}

	@Override
	public void setEcho(boolean on) {

		//Server "WILL ECHO" = client stops echoing locally (password entry)
		enqueue(new byte[] { (byte) IAC, (byte) (on ? WONT : WILL), (byte) ECHO });
	}

	/*---------------------------------------------------------------------
	 * readLine() - Read a line, handling CR/LF variants, backspace and
	 * 		telnet IAC sequences
	 *---------------------------------------------------------------------*/
	@Override
	public String readLine() throws IOException {

		ByteArrayOutputStream buf = new ByteArrayOutputStream();

		try {
			while(true) {

				int b = in.read();

				if(b < 0) {
					return null;
				}
				if(b == IAC) {
					handleIac();
					continue;
				}
				if(b == '\n' || b == 0) {
					if(lastWasCR) {			//second half of \r\n or \r\0
						lastWasCR = false;
						continue;
					}
					if(b == 0) {
						continue;
					}
					return decode(buf);
				}
				lastWasCR = false;

				if(b == '\r') {
					lastWasCR = true;
					return decode(buf);
				}
				if(b == 8 || b == 127) {	//backspace / delete
					byte[] bytes = buf.toByteArray();
					int len = bytes.length;
					while(len > 0 && (bytes[len - 1] & 0xC0) == 0x80) {	//UTF-8 continuation bytes
						len--;
					}
					buf.reset();
					buf.write(bytes, 0, Math.max(0, len - 1));
					continue;
				}
				if(b < 32 && b != '\t') {
					continue;
				}
				if(buf.size() < MAX_LINE) {
					buf.write(b);
				}
			}
		}
		catch(SocketTimeoutException e) {
			send("\n\nYou have been idle too long. The realm fades from view...\n");
			return null;
		}
	}

	private static String decode(ByteArrayOutputStream buf) {

		return new String(buf.toByteArray(), StandardCharsets.UTF_8);
	}

	private void handleIac() throws IOException {

		int cmd = in.read();

		if(cmd == WILL || cmd == WONT || cmd == DO || cmd == DONT) {
			in.read();	//option byte; we don't negotiate anything
		}
		else if(cmd == SB) {
			int prev = 0, c;
			while((c = in.read()) >= 0) {
				if(prev == IAC && c == SE) {
					break;
				}
				prev = c;
			}
		}
	}
}
