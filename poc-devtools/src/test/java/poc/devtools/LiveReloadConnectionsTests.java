package poc.devtools;

import org.junit.jupiter.api.Test;
import org.springframework.boot.devtools.classpath.ClassPathChangedEvent;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class LiveReloadConnectionsTests {

	private final LiveReloadConnections connections = new LiveReloadConnections();

	private final LiveReloadConnection connection = mock();

	@Test
	void givenNewInstanceThenShouldHaveNewInstanceId() {
		assertThat(new LiveReloadConnections().getInstanceId()).isNotEqualTo(this.connections.getInstanceId());
	}

	@Test
	void givenChangeNotRequiringRestartThenShouldTriggerReload() {
		this.connections.add(this.connection);
		this.connections.onApplicationEvent(new ClassPathChangedEvent(this, Set.of(), false));
		verify(this.connection).sendReload();
	}

	@Test
	void givenChangeRequiringRestartThenShouldNotTriggerReload() {
		this.connections.add(this.connection);
		this.connections.onApplicationEvent(new ClassPathChangedEvent(this, Set.of(), true));
		verify(this.connection, never()).sendReload();
	}

	@Test
	void givenRemovedConnectionThenShouldNotTriggerReload() {
		this.connections.add(this.connection);
		this.connections.remove(this.connection);
		this.connections.triggerReload();
		verify(this.connection, never()).sendReload();
	}

	@Test
	void givenDestroyedThenShouldCloseConnections() {
		this.connections.add(this.connection);
		this.connections.destroy();
		verify(this.connection).close();
	}

}
