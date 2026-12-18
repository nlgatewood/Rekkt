package rekkt.net;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import rekkt.engine.GameEngine;
import rekkt.engine.session.GameSession;
import rekkt.engine.util.Log;

/**
 *
 * @author nlgatewood
 * @Description Minimal HTTP server for the browser client. Serves the client
 * 				page and upgrades ".../ws" requests to a WebSocket game session.
 * 				Paths are matched on their last segment so it also works if
 * 				later placed behind nginx under a prefix like /rekkt/.
 *
 */

public class WebHandler implements GameServer.Handler {

	private static final String WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
	private static final int MAX_HEADER_BYTES = 8192;
	private static final int HANDSHAKE_TIMEOUT_MS = 10_000;

	/** Files the browser may request: last path segment -> classpath resource, content type */
	private static final Map<String,String[]> FILES = Map.of(
		"",           new String[] { "/rekkt/lib/web/index.html", "text/html; charset=utf-8" },
		"index.html", new String[] { "/rekkt/lib/web/index.html", "text/html; charset=utf-8" }
	);

	private static final Pattern IP_LITERAL = Pattern.compile("[0-9A-Fa-f:.]{2,45}");

	private final GameEngine engine;
	private final boolean trustProxy;

	/*---------------------------------------------------------------------
	 * CONSTRUCTOR - With trustProxy, connections from this machine (a
	 * 		local nginx doing TLS) are identified by the X-Real-IP /
	 * 		X-Forwarded-For header instead, so login limits apply per
	 * 		player rather than to everyone at once.
	 *---------------------------------------------------------------------*/
	public WebHandler(GameEngine engine, boolean trustProxy) {

		this.engine = engine;
		this.trustProxy = trustProxy;
	}

	/*---------------------------------------------------------------------
	 * clientIp(socket, req) - The forwarded address, if we trust it
	 *---------------------------------------------------------------------*/
	private String clientIp(Socket socket, Request req) {

		if(!trustProxy || !socket.getInetAddress().isLoopbackAddress()) {
			return null;
		}
		String ip = req.headers.get("x-real-ip");
		if(ip == null) {
			String fwd = req.headers.get("x-forwarded-for");
			ip = fwd == null ? null : fwd.split(",")[0];
		}
		ip = ip == null ? null : ip.strip();
		return ip != null && IP_LITERAL.matcher(ip).matches() ? ip : null;
	}

	/*---------------------------------------------------------------------
	 * handle(socket) - One HTTP request: a page, or a WebSocket upgrade
	 *---------------------------------------------------------------------*/
	@Override
	public void handle(Socket socket) throws IOException {

		boolean upgraded = false;

		try {
			socket.setSoTimeout(HANDSHAKE_TIMEOUT_MS);
			InputStream in = new BufferedInputStream(socket.getInputStream());
			OutputStream out = socket.getOutputStream();
			Request req = Request.read(in);

			if(req == null) {
				respond(out, 400, "text/plain", "Bad request");
				return;
			}

			String path = req.path;
			String last = path.substring(path.lastIndexOf('/') + 1);

			//WebSocket upgrade -> play
			if(last.equals("ws")) {

				String key = req.headers.get("sec-websocket-key");

				if(!"websocket".equalsIgnoreCase(req.headers.get("upgrade")) || key == null) {
					respond(out, 400, "text/plain", "Expected a WebSocket upgrade");
					return;
				}
				if(!sameOrigin(req)) {
					Log.warn("Rejected cross-origin WebSocket from " + req.headers.get("origin"));
					respond(out, 403, "text/plain", "Forbidden");
					return;
				}

				String accept = Base64.getEncoder().encodeToString(
						MessageDigest.getInstance("SHA-1").digest((key.strip() + WS_GUID).getBytes(StandardCharsets.US_ASCII)));

				out.write(("HTTP/1.1 101 Switching Protocols\r\n"
						+ "Upgrade: websocket\r\n"
						+ "Connection: Upgrade\r\n"
						+ "Sec-WebSocket-Accept: " + accept + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
				out.flush();

				String forwarded = clientIp(socket, req);
				Log.info("Web client connected from " + socket.getRemoteSocketAddress() + (forwarded != null ? " for " + forwarded : ""));
				upgraded = true;
				new GameSession(new WebSocketConnection(socket, in, forwarded), engine).run();
				return;
			}

			//Static page
			String[] file = FILES.get(last);

			if(!req.method.equals("GET") || file == null) {
				respond(out, req.method.equals("GET") ? 404 : 405, "text/plain", "Not found");
				return;
			}

			try(InputStream res = WebHandler.class.getResourceAsStream(file[0])) {
				if(res == null) {
					respond(out, 500, "text/plain", "Client page missing from build");
					return;
				}
				respond(out, 200, file[1], res.readAllBytes());
			}
		}
		catch(java.security.NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
		finally {
			if(!upgraded) {
				socket.close();		//plain HTTP request finished (game sessions close their own socket)
			}
		}
	}

	@Override
	public void reject(Socket socket) throws IOException {

		respond(socket.getOutputStream(), 503, "text/plain", "The realm is full. Please try again later.");
	}

	/*---------------------------------------------------------------------
	 * sameOrigin(req) - Only pages served by this server may connect
	 *---------------------------------------------------------------------*/
	private static boolean sameOrigin(Request req) {

		String origin = req.headers.get("origin");
		String host = req.headers.get("host");

		if(origin == null) {
			return true;	//non-browser client
		}
		try {
			return host != null && host.equalsIgnoreCase(URI.create(origin).getRawAuthority());
		}
		catch(IllegalArgumentException e) {
			return false;
		}
	}

	private static void respond(OutputStream out, int status, String type, String body) throws IOException {

		respond(out, status, type + "; charset=utf-8", body.getBytes(StandardCharsets.UTF_8));
	}

	private static void respond(OutputStream out, int status, String type, byte[] body) throws IOException {

		String reason = switch(status) {
			case 200 -> "OK";
			case 400 -> "Bad Request";
			case 403 -> "Forbidden";
			case 404 -> "Not Found";
			case 405 -> "Method Not Allowed";
			case 503 -> "Service Unavailable";
			default  -> "Error";
		};

		out.write(("HTTP/1.1 " + status + " " + reason + "\r\n"
				+ "Content-Type: " + type + "\r\n"
				+ "Content-Length: " + body.length + "\r\n"
				+ "Cache-Control: no-cache\r\n"
				+ "X-Content-Type-Options: nosniff\r\n"
				//Page may only run its own inline code, talk back to this server, and can't be framed
				+ "Content-Security-Policy: default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline';"
				+ " connect-src 'self' ws: wss:; frame-ancestors 'none'; base-uri 'none'; form-action 'none'\r\n"
				+ "X-Frame-Options: DENY\r\n"
				+ "Referrer-Policy: no-referrer\r\n"
				+ "Connection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
		out.write(body);
		out.flush();
	}

	/*---------------------------------------------------------------------
	 * Request - Parsed request line and headers (lowercase names)
	 *---------------------------------------------------------------------*/
	private static final class Request {

		String method;
		String path;
		final Map<String,String> headers = new HashMap<String,String>();

		static Request read(InputStream in) throws IOException {

			ByteArrayOutputStream buf = new ByteArrayOutputStream();
			int matched = 0;

			//Read up to the blank line ending the headers
			while(matched < 4) {
				int b = in.read();
				if(b < 0 || buf.size() >= MAX_HEADER_BYTES) {
					return null;
				}
				buf.write(b);
				matched = (b == (matched % 2 == 0 ? '\r' : '\n')) ? matched + 1 : (b == '\r' ? 1 : 0);
			}

			String[] lines = buf.toString(StandardCharsets.ISO_8859_1).split("\r\n");
			String[] requestLine = lines[0].split(" ");

			if(requestLine.length != 3 || !requestLine[1].startsWith("/")) {
				return null;
			}

			Request r = new Request();
			r.method = requestLine[0];
			String target = requestLine[1];
			int q = target.indexOf('?');
			r.path = q >= 0 ? target.substring(0, q) : target;

			for(int i = 1; i < lines.length; i++) {
				int colon = lines[i].indexOf(':');
				if(colon > 0) {
					r.headers.put(lines[i].substring(0, colon).strip().toLowerCase(Locale.ROOT), lines[i].substring(colon + 1).strip());
				}
			}
			return r;
		}
	}
}
