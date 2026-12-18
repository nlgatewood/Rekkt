package rekkt.net;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 *
 * @author nlgatewood
 * @Description A browser client over WebSocket (RFC 6455), after the HTTP
 * 				upgrade handshake done by WebHandler.
 *
 * 				Browser -> server: text messages, one command line each.
 * 				Server -> browser: JSON messages
 * 					{"t":"o","d":"<output text with ANSI colors>"}
 * 					{"t":"echo","on":false}     (hide input: password entry)
 * 					{"t":"status",...}          (side panel: HP, group, minimap)
 *
 */

public class WebSocketConnection extends SocketConnection {

	private static final int OP_CONTINUATION = 0x0, OP_TEXT = 0x1, OP_BINARY = 0x2, OP_CLOSE = 0x8, OP_PING = 0x9, OP_PONG = 0xA;
	private static final int MAX_MESSAGE = 4096;
	private static final int MAX_LINE = 512;

	private final Deque<String> lines = new ArrayDeque<String>();
	private volatile boolean closeSent;
	private final String forwardedHost;	//real client IP when behind a trusted proxy, else null

	/*---------------------------------------------------------------------
	 * CONSTRUCTOR
	 *---------------------------------------------------------------------*/
	public WebSocketConnection(Socket socket, InputStream in, String forwardedHost) throws IOException {

		super(socket, in);
		this.forwardedHost = forwardedHost;
	}

	@Override
	public String getRemoteHost() {

		return forwardedHost != null ? forwardedHost : super.getRemoteHost();
	}

	@Override
	public String getRemoteAddress() {

		return forwardedHost != null ? forwardedHost + " (via proxy)" : super.getRemoteAddress();
	}

	@Override
	protected byte[] encode(String text) {

		return frame(OP_TEXT, ("{\"t\":\"o\",\"d\":" + jsonQuote(text) + "}").getBytes(StandardCharsets.UTF_8));
	}

	@Override
	public void setEcho(boolean on) {

		enqueue(frame(OP_TEXT, ("{\"t\":\"echo\",\"on\":" + on + "}").getBytes(StandardCharsets.UTF_8)));
	}

	@Override
	public boolean wantsStatus() {

		return true;
	}

	@Override
	public void sendStatus(String json) {

		enqueue(frame(OP_TEXT, json.getBytes(StandardCharsets.UTF_8)));
	}

	/*---------------------------------------------------------------------
	 * readLine() - Next command from the browser, or null on disconnect
	 *---------------------------------------------------------------------*/
	@Override
	public String readLine() throws IOException {

		try {
			while(lines.isEmpty()) {

				String msg = readMessage();
				if(msg == null) {
					return null;
				}
				//A pasted block may hold several lines
				for(String line : msg.replace("\r", "").split("\n")) {
					lines.add(line.length() > MAX_LINE ? line.substring(0, MAX_LINE) : line);
				}
			}
			return lines.poll();
		}
		catch(SocketTimeoutException e) {
			send("\n\nYou have been idle too long. The realm fades from view...\n");
			return null;
		}
	}

	/*---------------------------------------------------------------------
	 * readMessage() - Read frames until a complete text message arrives.
	 * 		Answers pings; returns null on close or protocol violation.
	 *---------------------------------------------------------------------*/
	private String readMessage() throws IOException {

		ByteArrayOutputStream msg = new ByteArrayOutputStream();

		while(true) {

			int b0 = in.read();
			if(b0 < 0) {
				return null;
			}
			int b1 = readByte();

			boolean fin = (b0 & 0x80) != 0;
			int opcode = b0 & 0x0F;
			boolean masked = (b1 & 0x80) != 0;
			long len = b1 & 0x7F;

			if(len == 126) {
				len = (readByte() << 8) | readByte();
			}
			else if(len == 127) {
				len = 0;
				for(int i = 0; i < 8; i++) {
					len = (len << 8) | readByte();
				}
			}

			if(!masked) {
				sendClose(1002);	//clients must mask their frames
				return null;
			}
			if(len < 0 || len > MAX_MESSAGE || msg.size() + len > MAX_MESSAGE) {
				sendClose(1009);	//message too big
				return null;
			}

			byte[] mask = readFully(4);
			byte[] payload = readFully((int) len);
			for(int i = 0; i < payload.length; i++) {
				payload[i] ^= mask[i % 4];
			}

			switch(opcode) {
				case OP_CLOSE:
					sendClose(1000);
					return null;
				case OP_PING:
					enqueue(frame(OP_PONG, payload));
					continue;
				case OP_PONG:
					continue;
				case OP_TEXT:
				case OP_BINARY:
				case OP_CONTINUATION:
					msg.write(payload);
					if(fin) {
						return new String(msg.toByteArray(), StandardCharsets.UTF_8);
					}
					continue;
				default:
					sendClose(1002);
					return null;
			}
		}
	}

	private int readByte() throws IOException {

		int b = in.read();
		if(b < 0) {
			throw new EOFException();
		}
		return b;
	}

	private byte[] readFully(int n) throws IOException {

		byte[] b = in.readNBytes(n);
		if(b.length != n) {
			throw new EOFException();
		}
		return b;
	}

	/*---------------------------------------------------------------------
	 * close() - Send a close frame, then flush and close the socket
	 *---------------------------------------------------------------------*/
	@Override
	public void close() {

		sendClose(1000);
		super.close();
	}

	private void sendClose(int code) {

		if(closeSent) {
			return;
		}
		closeSent = true;
		enqueue(frame(OP_CLOSE, new byte[] { (byte) (code >> 8), (byte) code }));
	}

	/*---------------------------------------------------------------------
	 * frame(opcode, payload) - Build an unmasked server-to-client frame
	 *---------------------------------------------------------------------*/
	static byte[] frame(int opcode, byte[] payload) {

		ByteArrayOutputStream f = new ByteArrayOutputStream(payload.length + 10);
		int len = payload.length;

		f.write(0x80 | opcode);
		if(len < 126) {
			f.write(len);
		}
		else if(len < 65536) {
			f.write(126);
			f.write((len >> 8) & 0xFF);
			f.write(len & 0xFF);
		}
		else {
			f.write(127);
			for(int i = 7; i >= 0; i--) {
				f.write((int) (((long) len >> (8 * i)) & 0xFF));
			}
		}
		f.writeBytes(payload);
		return f.toByteArray();
	}

	/*---------------------------------------------------------------------
	 * jsonQuote(s) - JSON string literal
	 *---------------------------------------------------------------------*/
	public static String jsonQuote(String s) {

		StringBuilder sb = new StringBuilder(s.length() + 16).append('"');

		for(int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			switch(c) {
				case '"':  sb.append("\\\""); break;
				case '\\': sb.append("\\\\"); break;
				case '\n': sb.append("\\n"); break;
				case '\r': break;
				case '\t': sb.append("\\t"); break;
				default:
					if(c < 0x20 || c == 0x2028 || c == 0x2029) {
						sb.append(String.format("\\u%04x", (int) c));
					}
					else {
						sb.append(c);
					}
			}
		}
		return sb.append('"').toString();
	}
}
