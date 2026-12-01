package poc.devtools;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.Locale;

/**
 * LiveReload WebSocket endpoint, using Servlet HTTP upgrade so that it doesn't require a WebSocket implementation.
 * The path info is the ID of the application instance that rendered the client's page.
 */
class LiveReloadEndpointServlet extends HttpServlet {

	static final String PATH = "/livereload";

	private static final String WEBSOCKET_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";

	private final LiveReloadConnections connections;

	LiveReloadEndpointServlet(LiveReloadConnections connections) {
		this.connections = connections;
	}

	@Override
	protected void doGet(HttpServletRequest request, HttpServletResponse response)
			throws ServletException, IOException {
		String key = request.getHeader("Sec-WebSocket-Key");
		if (!isWebSocketUpgrade(request) || key == null) {
			response.sendError(HttpServletResponse.SC_BAD_REQUEST);
			return;
		}
		response.setStatus(HttpServletResponse.SC_SWITCHING_PROTOCOLS);
		response.setHeader("Upgrade", "websocket");
		response.setHeader("Connection", "Upgrade");
		response.setHeader("Sec-WebSocket-Accept", acceptKey(key.trim()));
		LiveReloadConnection connection = request.upgrade(LiveReloadConnection.class);
		connection.configure(this.connections, isStale(request));
	}

	private static boolean isWebSocketUpgrade(HttpServletRequest request) {
		String connection = request.getHeader("Connection");
		return "websocket".equalsIgnoreCase(request.getHeader("Upgrade")) && connection != null
				&& connection.toLowerCase(Locale.ROOT).contains("upgrade")
				&& "13".equals(request.getHeader("Sec-WebSocket-Version"));
	}

	// a missing ID isn't considered stale, as reloading such a client would make it reconnect and reload again
	private boolean isStale(HttpServletRequest request) {
		String pathInfo = request.getPathInfo();
		String instanceId = (pathInfo != null) ? pathInfo.substring(1) : "";
		return !instanceId.isEmpty() && !instanceId.equals(this.connections.getInstanceId());
	}

	private static String acceptKey(String key) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-1");
			return Base64.getEncoder()
				.encodeToString(digest.digest((key + WEBSOCKET_GUID).getBytes(StandardCharsets.US_ASCII)));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
