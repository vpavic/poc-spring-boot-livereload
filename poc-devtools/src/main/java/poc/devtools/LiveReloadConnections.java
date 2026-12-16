package poc.devtools;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.devtools.classpath.ClassPathChangedEvent;
import org.springframework.context.ApplicationListener;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks the LiveReload connections of the current application instance. The instance ID changes with every
 * restart, which lets clients that reconnect after a restart be told apart from clients that loaded the page from
 * the current instance.
 */
class LiveReloadConnections implements ApplicationListener<ClassPathChangedEvent>, DisposableBean {

	private static final Log logger = LogFactory.getLog(LiveReloadConnections.class);

	private final String instanceId = UUID.randomUUID().toString();

	private final Set<LiveReloadConnection> connections = ConcurrentHashMap.newKeySet();

	String getInstanceId() {
		return this.instanceId;
	}

	void add(LiveReloadConnection connection) {
		this.connections.add(connection);
	}

	void remove(LiveReloadConnection connection) {
		this.connections.remove(connection);
	}

	void triggerReload() {
		logger.debug("Triggering reload of " + this.connections.size() + " LiveReload connection(s)");
		for (LiveReloadConnection connection : this.connections) {
			connection.sendReload();
		}
	}

	@Override
	public void onApplicationEvent(ClassPathChangedEvent event) {
		// changes that require a restart are covered by clients reconnecting with a stale instance ID
		if (!event.isRestartRequired()) {
			triggerReload();
		}
	}

	@Override
	public void destroy() {
		for (LiveReloadConnection connection : this.connections) {
			connection.close();
		}
	}

}
