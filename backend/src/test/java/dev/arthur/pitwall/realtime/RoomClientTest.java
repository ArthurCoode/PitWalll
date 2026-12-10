package dev.arthur.pitwall.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

class RoomClientTest {

	private final List<String> sent = new ArrayList<>();

	private RoomClient client;

	@BeforeEach
	void setUp() throws Exception {
		WebSocketSession session = mock(WebSocketSession.class);
		when(session.isOpen()).thenReturn(true);
		doAnswer(inv -> sent.add(((TextMessage) inv.getArgument(0)).getPayload())).when(session).sendMessage(any());
		client = new RoomClient(session);
	}

	@Test
	void deltasArrivingBeforeTheSnapshotWaitAndOnlyNewerOnesAreSent() {
		client.deliver(10, "d10");
		client.deliver(11, "d11");
		client.deliver(12, "d12");

		assertThat(sent).isEmpty();

		client.snapshot(11, "snap@11");

		assertThat(sent).containsExactly("snap@11", "d12");
	}

	@Test
	void afterTheSnapshotOlderDeltasAreDropped() {
		client.snapshot(20, "snap@20");
		client.deliver(19, "d19");
		client.deliver(20, "d20");
		client.deliver(21, "d21");

		assertThat(sent).containsExactly("snap@20", "d21");
	}

	@Test
	void resyncBuffersAgainUntilTheNewSnapshot() {
		client.snapshot(5, "snap@5");
		client.awaitSnapshot();
		client.deliver(6, "d6");
		client.deliver(7, "d7");
		client.snapshot(6, "snap@6");

		assertThat(sent).containsExactly("snap@5", "snap@6", "d7");
	}

	@Test
	void controlMessagesWaitForTheSnapshotAndKeepTheirOrder() {
		client.control("status-1");
		client.deliver(3, "d3");
		client.snapshot(2, "snap@2");
		client.control("status-2");

		assertThat(sent).containsExactly("snap@2", "status-1", "d3", "status-2");
	}

}
