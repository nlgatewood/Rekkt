package rekkt.net;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import rekkt.engine.util.Log;

/**
 *
 * @author nlgatewood
 * @Description Accepts connections on one or more ports (telnet, web) and
 * 				hands each to that port's Handler on its own thread. All
 * 				listeners share one total connection limit and one
 * 				per-address limit, so a single client can't take every slot.
 *
 */

public class GameServer {

	/** What to do with an accepted socket. */
	public interface Handler {

		void handle(Socket socket) throws IOException;

		/** Called instead of handle() when the server (or this address) is at its limit. */
		default void reject(Socket socket) throws IOException {
			socket.getOutputStream().write("The realm is full. Please try again later.\r\n".getBytes(StandardCharsets.UTF_8));
		}
	}

	private final int maxConnections;
	private final int maxPerAddress;
	private final Map<InetAddress,Integer> perAddress = new HashMap<InetAddress,Integer>();	//guarded by this
	private int active;																		//guarded by this

	public GameServer(int maxConnections, int maxPerAddress) {

		this.maxConnections = maxConnections;
		this.maxPerAddress = maxPerAddress;
	}

	/*---------------------------------------------------------------------
	 * listen(label, bind, port, handler) - Bind now (so a port clash fails
	 * 		at startup) and accept connections on a background thread
	 *---------------------------------------------------------------------*/
	public void listen(String label, String bindAddress, int port, Handler handler) throws IOException {

		ServerSocket server = new ServerSocket();
		server.setReuseAddress(true);
		server.bind(new InetSocketAddress(bindAddress, port));
		Log.info(label + " listening on " + server.getLocalSocketAddress());

		Thread acceptor = new Thread(() -> acceptLoop(server, handler), "accept-" + label);
		acceptor.start();	//non-daemon: keeps the JVM alive
	}

	private void acceptLoop(ServerSocket server, Handler handler) {

		while(true) {

			Socket socket;

			try {
				socket = server.accept();
			}
			catch(IOException e) {
				Log.error("Accept failed", e);
				continue;
			}

			InetAddress addr = socket.getInetAddress();

			if(!acquire(addr)) {
				Log.warn("Connection limit reached; rejected " + addr.getHostAddress());
				try(socket) {
					socket.setSoTimeout(2000);
					handler.reject(socket);
				}
				catch(IOException ignored) {
				}
				continue;
			}

			Thread t = new Thread(() -> run(socket, handler), "session-" + socket.getRemoteSocketAddress());
			t.setDaemon(true);
			t.start();
		}
	}

	private void run(Socket socket, Handler handler) {

		try {
			handler.handle(socket);
		}
		catch(IOException e) {
			Log.warn("Connection from " + socket.getRemoteSocketAddress() + " failed: " + e.getMessage());
			try { socket.close(); } catch(IOException ignored) {}
		}
		catch(RuntimeException e) {
			Log.error("Connection handler crashed", e);
			try { socket.close(); } catch(IOException ignored) {}
		}
		finally {
			release(socket.getInetAddress());
		}
	}

	/*---------------------------------------------------------------------
	 * acquire / release - Count connections in total and per address
	 *---------------------------------------------------------------------*/
	private synchronized boolean acquire(InetAddress addr) {

		int mine = perAddress.getOrDefault(addr, 0);

		if(active >= maxConnections || mine >= maxPerAddress) {
			return false;
		}
		active++;
		perAddress.put(addr, mine + 1);
		return true;
	}

	private synchronized void release(InetAddress addr) {

		active--;
		int mine = perAddress.getOrDefault(addr, 1) - 1;

		if(mine <= 0) {
			perAddress.remove(addr);
		}
		else {
			perAddress.put(addr, mine);
		}
	}
}
