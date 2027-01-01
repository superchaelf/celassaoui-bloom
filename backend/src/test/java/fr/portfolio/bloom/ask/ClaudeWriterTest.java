package fr.portfolio.bloom.ask;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.sun.net.httpserver.HttpServer;
import fr.portfolio.bloom.search.Source;
import fr.portfolio.bloom.search.Source.Kind;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.ai.anthropic.AnthropicChatModel;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.client.ChatClient;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

/** Checks the request sent to Claude with a fake server: no real call, no cost. */
class ClaudeWriterTest {

	private static final List<Source> SOURCES = List
		.of(new Source(1, Kind.COURSE, "c", "Agents Course", "HF", "https://x.test", "Free {course}", 0.9));

	private final List<String> requests = new CopyOnWriteArrayList<>();

	private String stopReason = "end_turn";

	private HttpServer server;

	private ClaudeWriter writer;

	@BeforeEach
	void start() throws Exception {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/v1/messages", exchange -> {
			requests.add(new String(exchange.getRequestBody().readAllBytes(), UTF_8));
			byte[] body = answer().getBytes(UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
			exchange.sendResponseHeaders(200, body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
		server.start();
		var options = AnthropicChatOptions.builder()
			.baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
			.apiKey("test-key")
			.model("claude-opus-5-6")
			.maxTokens(16000)
			.build();
		writer = new ClaudeWriter(ChatClient.builder(AnthropicChatModel.builder().options(options).build()));
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	@Test
	void sendsTheSourcesAndAssemblesTheAnswer() {
		assertThat(write()).isEqualTo("Start here [1]");
		assertThat(requests.get(0)).contains("claude-opus-5-6", "Free {course}", "Which {one}?", "\"stream\":true");
	}

	@Test
	void reportsARefusal() {
		stopReason = "refusal";
		assertThat(write()).contains("declined");
	}

	private String write() {
		return String.join("", writer.write("Which {one}?", SOURCES).collectList().block());
	}

	private String answer() {
		return """
				event: message_start
				data: {"type":"message_start","message":{"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-6","content":[],"stop_reason":null,"stop_sequence":null,"usage":{"input_tokens":10,"output_tokens":1}}}

				event: content_block_start
				data: {"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}

				event: content_block_delta
				data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Start here [1]"}}

				event: content_block_stop
				data: {"type":"content_block_stop","index":0}

				event: message_delta
				data: {"type":"message_delta","delta":{"stop_reason":"%s","stop_sequence":null},"usage":{"output_tokens":5}}

				event: message_stop
				data: {"type":"message_stop"}

				""".formatted(stopReason);
	}

}
