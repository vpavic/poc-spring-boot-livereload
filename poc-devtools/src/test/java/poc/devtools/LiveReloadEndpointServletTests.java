package poc.devtools;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpUpgradeHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import poc.devtools.TestWebConnection.Frame;

import static org.assertj.core.api.Assertions.assertThat;
import static poc.devtools.LiveReloadConnection.HELLO;
import static poc.devtools.LiveReloadConnection.RELOAD;

class LiveReloadEndpointServletTests {

	private final LiveReloadConnections connections = new LiveReloadConnections();

	private final LiveReloadEndpointServlet servlet = new LiveReloadEndpointServlet(this.connections);

	@Test
	void givenUpgradeRequestThenShouldSwitchProtocols() throws Exception {
		UpgradeRequest request = upgradeRequest("/" + this.connections.getInstanceId());
		MockHttpServletResponse response = new MockHttpServletResponse();
		this.servlet.service(request, response);
		assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_SWITCHING_PROTOCOLS);
		assertThat(response.getHeader("Upgrade")).isEqualTo("websocket");
		assertThat(response.getHeader("Connection")).isEqualTo("Upgrade");
		// sample key and accept value from RFC 6455
		assertThat(response.getHeader("Sec-WebSocket-Accept")).isEqualTo("s3pPLMBiTxaQ9kYGzzhZRbK+xOo=");
		assertThat(request.handler).isInstanceOf(LiveReloadConnection.class);
	}

	@ParameterizedTest
	@ValueSource(strings = { "Upgrade", "Connection", "Sec-WebSocket-Key", "Sec-WebSocket-Version" })
	void givenIncompleteUpgradeRequestThenShouldRespondWithBadRequest(String missingHeader) throws Exception {
		UpgradeRequest request = upgradeRequest("/" + this.connections.getInstanceId());
		request.removeHeader(missingHeader);
		MockHttpServletResponse response = new MockHttpServletResponse();
		this.servlet.service(request, response);
		assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
		assertThat(request.handler).isNull();
	}

	@Test
	void givenCurrentInstanceIdThenShouldNotTriggerReload() throws Exception {
		assertThat(connect("/" + this.connections.getInstanceId())).containsExactly(HELLO);
	}

	@Test
	void givenStaleInstanceIdThenShouldTriggerReload() throws Exception {
		assertThat(connect("/previous-instance")).containsExactly(HELLO, RELOAD);
	}

	@Test
	void givenNoInstanceIdThenShouldNotTriggerReload() throws Exception {
		assertThat(connect(null)).containsExactly(HELLO);
	}

	private String[] connect(String pathInfo) throws Exception {
		UpgradeRequest request = upgradeRequest(pathInfo);
		this.servlet.service(request, new MockHttpServletResponse());
		TestWebConnection webConnection = new TestWebConnection();
		request.handler.init(webConnection);
		return webConnection.sentFrames().stream().map(Frame::text).toArray(String[]::new);
	}

	private static UpgradeRequest upgradeRequest(String pathInfo) {
		UpgradeRequest request = new UpgradeRequest();
		request.setMethod("GET");
		request.setServletPath(LiveReloadEndpointServlet.PATH);
		request.setPathInfo(pathInfo);
		request.addHeader("Upgrade", "websocket");
		request.addHeader("Connection", "keep-alive, Upgrade");
		request.addHeader("Sec-WebSocket-Key", "dGhlIHNhbXBsZSBub25jZQ==");
		request.addHeader("Sec-WebSocket-Version", "13");
		return request;
	}

	/**
	 * Request that instantiates the upgrade handler, like a container would.
	 */
	static class UpgradeRequest extends MockHttpServletRequest {

		HttpUpgradeHandler handler;

		@Override
		public <T extends HttpUpgradeHandler> T upgrade(Class<T> handlerClass) {
			try {
				T handler = handlerClass.getConstructor().newInstance();
				this.handler = handler;
				return handler;
			}
			catch (ReflectiveOperationException ex) {
				throw new IllegalStateException(ex);
			}
		}

	}

}
