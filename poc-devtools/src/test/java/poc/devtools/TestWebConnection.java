package poc.devtools;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.WebConnection;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * {@link WebConnection} for testing, which feeds client frames to the read listener and decodes the frames written
 * by the server.
 */
class TestWebConnection implements WebConnection {

	private final TestInputStream inputStream = new TestInputStream();

	private final ByteArrayOutputStream written = new ByteArrayOutputStream();

	private final ServletOutputStream outputStream = new ServletOutputStream() {

		@Override
		public void write(int b) {
			TestWebConnection.this.written.write(b);
		}

		@Override
		public boolean isReady() {
			return true;
		}

		@Override
		public void setWriteListener(WriteListener writeListener) {
			throw new UnsupportedOperationException();
		}

	};

	private boolean closed;

	@Override
	public ServletInputStream getInputStream() {
		return this.inputStream;
	}

	@Override
	public ServletOutputStream getOutputStream() {
		return this.outputStream;
	}

	@Override
	public void close() {
		this.closed = true;
	}

	boolean isClosed() {
		return this.closed;
	}

	void receive(byte[]... chunks) throws IOException {
		for (byte[] chunk : chunks) {
			this.inputStream.chunks.add(chunk);
		}
		this.inputStream.listener.onDataAvailable();
	}

	void receiveEndOfStream() throws IOException {
		this.inputStream.endOfStream = true;
		this.inputStream.listener.onDataAvailable();
	}

	/**
	 * Decode the (unmasked) frames written by the server.
	 */
	List<Frame> sentFrames() {
		byte[] data = this.written.toByteArray();
		List<Frame> frames = new ArrayList<>();
		int position = 0;
		while (position < data.length) {
			int opcode = data[position] & 0x0F;
			int length = data[position + 1] & 0x7F;
			int headerLength = 2;
			if (length == 126) {
				length = ((data[position + 2] & 0xFF) << 8) | (data[position + 3] & 0xFF);
				headerLength = 4;
			}
			byte[] payload = new byte[length];
			System.arraycopy(data, position + headerLength, payload, 0, length);
			frames.add(new Frame(opcode, payload));
			position += headerLength + length;
		}
		return frames;
	}

	/**
	 * Create a masked client frame.
	 */
	static byte[] clientFrame(boolean finalFragment, int opcode, byte[] payload) {
		ByteArrayOutputStream frame = new ByteArrayOutputStream();
		frame.write((finalFragment ? 0x80 : 0) | opcode);
		if (payload.length < 126) {
			frame.write(0x80 | payload.length);
		}
		else {
			frame.write(0x80 | 126);
			frame.write(payload.length >> 8);
			frame.write(payload.length);
		}
		byte[] mask = { 0x12, 0x34, 0x56, 0x78 };
		frame.writeBytes(mask);
		for (int i = 0; i < payload.length; i++) {
			frame.write(payload[i] ^ mask[i % 4]);
		}
		return frame.toByteArray();
	}

	static byte[] clientFrame(int opcode, String payload) {
		return clientFrame(true, opcode, payload.getBytes(StandardCharsets.UTF_8));
	}

	record Frame(int opcode, byte[] payload) {

		String text() {
			return new String(this.payload, StandardCharsets.UTF_8);
		}

	}

	private static final class TestInputStream extends ServletInputStream {

		private final Deque<byte[]> chunks = new ArrayDeque<>();

		private boolean endOfStream;

		private ReadListener listener;

		@Override
		public boolean isFinished() {
			return this.endOfStream && this.chunks.isEmpty();
		}

		@Override
		public boolean isReady() {
			return !this.chunks.isEmpty() || this.endOfStream;
		}

		@Override
		public void setReadListener(ReadListener readListener) {
			this.listener = readListener;
		}

		@Override
		public int read() {
			throw new UnsupportedOperationException();
		}

		@Override
		public int read(byte[] buffer, int offset, int length) {
			byte[] chunk = this.chunks.poll();
			if (chunk == null) {
				return -1;
			}
			System.arraycopy(chunk, 0, buffer, offset, chunk.length);
			return chunk.length;
		}

	}

}
