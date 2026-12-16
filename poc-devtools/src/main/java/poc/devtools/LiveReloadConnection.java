package poc.devtools;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpUpgradeHandler;
import jakarta.servlet.http.WebConnection;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * A single LiveReload connection, speaking the subset of the WebSocket protocol LiveReload needs: small unfragmented
 * text frames, ping/pong and close.
 */
public class LiveReloadConnection implements HttpUpgradeHandler, ReadListener {

	private static final Log logger = LogFactory.getLog(LiveReloadConnection.class);

	static final String HELLO = "{\"command\":\"hello\",\"protocols\":[\"http://livereload.com/protocols/official-7\"],"
			+ "\"serverName\":\"spring-boot\"}";

	static final String RELOAD = "{\"command\":\"reload\",\"path\":\"/\"}";

	static final int OPCODE_TEXT = 0x1;

	static final int OPCODE_CLOSE = 0x8;

	static final int OPCODE_PING = 0x9;

	static final int OPCODE_PONG = 0xA;

	private static final int MAX_PAYLOAD_LENGTH = 64 * 1024;

	private final byte[] readBuffer = new byte[4096];

	private final ByteArrayOutputStream pending = new ByteArrayOutputStream();

	private LiveReloadConnections connections;

	private boolean stale;

	private WebConnection webConnection;

	private ServletInputStream inputStream;

	private ServletOutputStream outputStream;

	private volatile boolean closed;

	// instantiated by the container on HttpServletRequest#upgrade
	public LiveReloadConnection() {
	}

	void configure(LiveReloadConnections connections, boolean stale) {
		this.connections = connections;
		this.stale = stale;
	}

	@Override
	public void init(WebConnection webConnection) {
		this.webConnection = webConnection;
		try {
			this.inputStream = webConnection.getInputStream();
			this.outputStream = webConnection.getOutputStream();
			this.connections.add(this);
			sendText(HELLO);
			if (this.stale) {
				logger.debug("LiveReload client connected with a stale instance ID, triggering reload");
				sendText(RELOAD);
			}
			this.inputStream.setReadListener(this);
		}
		catch (IOException ex) {
			logger.debug("Failed to initialize LiveReload connection", ex);
			close();
		}
	}

	void sendReload() {
		try {
			sendText(RELOAD);
		}
		catch (IOException ex) {
			logger.debug("Failed to send LiveReload reload command", ex);
			close();
		}
	}

	@Override
	public void onDataAvailable() throws IOException {
		while (!this.closed && this.inputStream.isReady()) {
			int read = this.inputStream.read(this.readBuffer);
			if (read == -1) {
				close();
				return;
			}
			this.pending.write(this.readBuffer, 0, read);
			processFrames();
		}
	}

	private void processFrames() throws IOException {
		byte[] data = this.pending.toByteArray();
		int position = 0;
		while (!this.closed && data.length - position >= 2) {
			boolean finalFragment = (data[position] & 0x80) != 0;
			int opcode = data[position] & 0x0F;
			boolean masked = (data[position + 1] & 0x80) != 0;
			long length = data[position + 1] & 0x7F;
			int headerLength = 2;
			if (length == 126) {
				if (data.length - position < 4) {
					break;
				}
				length = ((data[position + 2] & 0xFF) << 8) | (data[position + 3] & 0xFF);
				headerLength = 4;
			}
			else if (length == 127) {
				if (data.length - position < 10) {
					break;
				}
				length = 0;
				for (int i = 0; i < 8; i++) {
					length = (length << 8) | (data[position + 2 + i] & 0xFF);
				}
				headerLength = 10;
			}
			if (!finalFragment || length > MAX_PAYLOAD_LENGTH) {
				logger.debug("Unsupported LiveReload frame, closing connection");
				close();
				return;
			}
			int maskLength = masked ? 4 : 0;
			if (data.length - position < headerLength + maskLength + length) {
				break;
			}
			byte[] payload = new byte[(int) length];
			System.arraycopy(data, position + headerLength + maskLength, payload, 0, payload.length);
			if (masked) {
				for (int i = 0; i < payload.length; i++) {
					payload[i] ^= data[position + headerLength + (i % 4)];
				}
			}
			position += headerLength + maskLength + payload.length;
			handleFrame(opcode, payload);
		}
		this.pending.reset();
		this.pending.write(data, position, data.length - position);
	}

	private void handleFrame(int opcode, byte[] payload) throws IOException {
		switch (opcode) {
			case OPCODE_PING -> sendFrame(OPCODE_PONG, payload);
			case OPCODE_CLOSE -> {
				sendFrame(OPCODE_CLOSE, new byte[0]);
				close();
			}
			default -> {
				// client hello and info messages, and pongs, don't need a response
			}
		}
	}

	private void sendText(String text) throws IOException {
		sendFrame(OPCODE_TEXT, text.getBytes(StandardCharsets.UTF_8));
	}

	private synchronized void sendFrame(int opcode, byte[] payload) throws IOException {
		if (this.closed) {
			return;
		}
		this.outputStream.write(0x80 | opcode);
		if (payload.length < 126) {
			this.outputStream.write(payload.length);
		}
		else {
			this.outputStream.write(126);
			this.outputStream.write(payload.length >> 8);
			this.outputStream.write(payload.length);
		}
		this.outputStream.write(payload);
		this.outputStream.flush();
	}

	@Override
	public void onAllDataRead() {
		close();
	}

	@Override
	public void onError(Throwable ex) {
		if (ex instanceof EOFException) {
			logger.trace("LiveReload client disconnected");
		}
		else {
			logger.debug("LiveReload connection error", ex);
		}
		close();
	}

	void close() {
		if (this.closed) {
			return;
		}
		this.closed = true;
		this.connections.remove(this);
		try {
			this.webConnection.close();
		}
		catch (Exception ex) {
			logger.debug("Failed to close LiveReload connection", ex);
		}
	}

	@Override
	public void destroy() {
		this.closed = true;
		if (this.connections != null) {
			this.connections.remove(this);
		}
	}

}
