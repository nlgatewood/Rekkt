package rekkt.net;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

import rekkt.engine.util.Log;

/**
 *
 * @author nlgatewood
 * @Description Base for network connections (telnet, websocket). Output is
 * 				written by a dedicated thread from a bounded queue, so a slow or
 * 				stalled client can never freeze the game.
 *
 */

public abstract class SocketConnection extends Connection {

	protected static final int IDLE_TIMEOUT_MS = 30 * 60 * 1000;
	private static final int MAX_QUEUED_WRITES = 2000;
	private static final byte[] CLOSE = new byte[0];

	private final Socket socket;
	protected final InputStream in;
	private final OutputStream out;
	private final String remote;
	private final BlockingQueue<byte[]> queue = new LinkedBlockingQueue<byte[]>(MAX_QUEUED_WRITES);
	private volatile boolean closed;

	/*---------------------------------------------------------------------
	 * CONSTRUCTOR - 'in' may be a buffered stream already partly read
	 * 		(e.g. after an HTTP handshake), so it is passed in.
	 *---------------------------------------------------------------------*/
	protected SocketConnection(Socket socket, InputStream in) throws IOException {

		this.socket = socket;
		this.in = in;
		this.out = socket.getOutputStream();
		this.remote = String.valueOf(socket.getRemoteSocketAddress());

		socket.setTcpNoDelay(true);
		socket.setKeepAlive(true);
		socket.setSoTimeout(IDLE_TIMEOUT_MS);

		Thread writer = new Thread(this::writerLoop, "writer-" + remote);
		writer.setDaemon(true);
		writer.start();
	}

	/*---------------------------------------------------------------------
	 * encode(text) - Turn rendered output text into bytes on the wire
	 *---------------------------------------------------------------------*/
	protected abstract byte[] encode(String text);

	@Override
	protected void writeRaw(String text) {

		enqueue(encode(text));
	}

	/*---------------------------------------------------------------------
	 * writerLoop() - Drain the output queue to the socket
	 *---------------------------------------------------------------------*/
	private void writerLoop() {

		try {
			while(true) {
				byte[] b = queue.take();
				if(b == CLOSE) {
					break;
				}
				out.write(b);
				out.flush();
			}
		}
		catch(IOException | InterruptedException e) {
			//client went away
		}
		finally {
			forceClose();
		}
	}

	protected void enqueue(byte[] b) {

		if(closed) {
			return;
		}
		if(!queue.offer(b)) {
			Log.warn("Output queue overflow, dropping " + remote);
			forceClose();
		}
	}

	/*---------------------------------------------------------------------
	 * close() - Flush any pending output, then close the socket
	 *---------------------------------------------------------------------*/
	@Override
	public void close() {

		if(closed) {
			return;
		}
		if(!queue.offer(CLOSE)) {
			forceClose();
		}
	}

	private void forceClose() {

		closed = true;
		try {
			socket.close();
		}
		catch(IOException ignored) {
		}
	}

	protected boolean isClosed() {

		return closed;
	}

	@Override
	public String getRemoteAddress() {

		return remote;
	}

	@Override
	public String getRemoteHost() {

		return socket.getInetAddress().getHostAddress();
	}

	@Override
	public void setReadTimeout(int ms) {

		try {
			socket.setSoTimeout(ms);
		}
		catch(IOException e) {
			forceClose();
		}
	}
}
