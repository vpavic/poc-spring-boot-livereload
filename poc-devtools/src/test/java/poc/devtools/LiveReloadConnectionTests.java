package poc.devtools;

import org.junit.jupiter.api.Test;
import poc.devtools.TestWebConnection.Frame;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static poc.devtools.LiveReloadConnection.HELLO;
import static poc.devtools.LiveReloadConnection.OPCODE_CLOSE;
import static poc.devtools.LiveReloadConnection.OPCODE_PING;
import static poc.devtools.LiveReloadConnection.OPCODE_PONG;
import static poc.devtools.LiveReloadConnection.OPCODE_TEXT;
import static poc.devtools.LiveReloadConnection.RELOAD;
import static poc.devtools.TestWebConnection.clientFrame;

class LiveReloadConnectionTests {

	private final LiveReloadConnections connections = new LiveReloadConnections();

	private final TestWebConnection webConnection = new TestWebConnection();

	@Test
	void givenCurrentClientWhenInitializedThenShouldSendHelloOnly() {
		init(false);
		assertThat(sentTexts()).containsExactly(HELLO);
	}

	@Test
	void givenStaleClientWhenInitializedThenShouldSendHelloAndReload() {
		init(true);
		assertThat(sentTexts()).containsExactly(HELLO, RELOAD);
	}

	@Test
	void givenReloadTriggeredThenShouldSendReload() {
		init(false);
		this.connections.triggerReload();
		assertThat(sentTexts()).containsExactly(HELLO, RELOAD);
	}

	@Test
	void givenClientMessagesThenShouldNotRespond() throws Exception {
		init(false);
		this.webConnection.receive(clientFrame(OPCODE_TEXT, "{\"command\":\"hello\"}"),
				clientFrame(OPCODE_TEXT, "{\"command\":\"info\",\"url\":\"http://localhost/\"}"));
		assertThat(sentTexts()).containsExactly(HELLO);
		assertThat(this.webConnection.isClosed()).isFalse();
	}

	@Test
	void givenPingThenShouldRespondWithPong() throws Exception {
		init(false);
		this.webConnection.receive(clientFrame(OPCODE_PING, "ping"));
		Frame pong = lastSentFrame();
		assertThat(pong.opcode()).isEqualTo(OPCODE_PONG);
		assertThat(pong.text()).isEqualTo("ping");
	}

	@Test
	void givenCloseFrameThenShouldRespondWithCloseAndStopSending() throws Exception {
		init(false);
		this.webConnection.receive(clientFrame(OPCODE_CLOSE, ""));
		assertThat(lastSentFrame().opcode()).isEqualTo(OPCODE_CLOSE);
		assertThat(this.webConnection.isClosed()).isTrue();
		this.connections.triggerReload();
		assertThat(sentTexts()).containsExactly(HELLO);
	}

	@Test
	void givenFramesSplitAcrossReadsThenShouldProcessThemOnceComplete() throws Exception {
		init(false);
		// a text frame with an extended (16-bit) length, followed by a ping, delivered in arbitrary chunks
		byte[] text = clientFrame(true, OPCODE_TEXT, "x".repeat(200).getBytes(StandardCharsets.UTF_8));
		byte[] ping = clientFrame(OPCODE_PING, "ping");
		byte[] data = new byte[text.length + ping.length];
		System.arraycopy(text, 0, data, 0, text.length);
		System.arraycopy(ping, 0, data, text.length, ping.length);
		this.webConnection.receive(Arrays.copyOfRange(data, 0, 3), Arrays.copyOfRange(data, 3, text.length + 2));
		assertThat(this.webConnection.sentFrames()).hasSize(1);
		this.webConnection.receive(Arrays.copyOfRange(data, text.length + 2, data.length));
		assertThat(lastSentFrame().opcode()).isEqualTo(OPCODE_PONG);
	}

	@Test
	void givenEndOfStreamThenShouldCloseConnection() throws Exception {
		init(false);
		this.webConnection.receiveEndOfStream();
		assertThat(this.webConnection.isClosed()).isTrue();
		this.connections.triggerReload();
		assertThat(sentTexts()).containsExactly(HELLO);
	}

	@Test
	void givenFragmentedFrameThenShouldCloseConnection() throws Exception {
		init(false);
		this.webConnection.receive(clientFrame(false, OPCODE_TEXT, "partial".getBytes(StandardCharsets.UTF_8)));
		assertThat(this.webConnection.isClosed()).isTrue();
	}

	private void init(boolean stale) {
		LiveReloadConnection connection = new LiveReloadConnection();
		connection.configure(this.connections, stale);
		connection.init(this.webConnection);
	}

	private Frame lastSentFrame() {
		return this.webConnection.sentFrames().get(this.webConnection.sentFrames().size() - 1);
	}

	private String[] sentTexts() {
		return this.webConnection.sentFrames()
			.stream()
			.filter((frame) -> frame.opcode() == OPCODE_TEXT)
			.map(Frame::text)
			.toArray(String[]::new);
	}

}
