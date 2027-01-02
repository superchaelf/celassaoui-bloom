package fr.portfolio.bloom.ask;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Checks the request sent to the judge and how its verdict is read, with a fake server: no real call, no cost. */
class JudgeTest {

	private final AtomicReference<String> request = new AtomicReference<>();

	private String stopReason = "end_turn";

	private HttpServer server;

	private Judge judge;

	@BeforeEach
	void start() throws Exception {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/v1/messages", exchange -> {
			request.set(new String(exchange.getRequestBody().readAllBytes(), UTF_8));
			byte[] body = """
					{"id":"msg_1","type":"message","role":"assistant","model":"claude-sonnet-5-6","stop_reason":"%s","stop_sequence":null,
					"usage":{"input_tokens":10,"output_tokens":5},"content":[{"type":"text","text":"{\\"supported\\":{\\"reason\\":\\"The price is invented.\\",\\"ok\\":false},\\"answers\\":{\\"reason\\":\\"Yes.\\",\\"ok\\":true},\\"language\\":{\\"reason\\":\\"Same.\\",\\"ok\\":true}}"}]}"""
				.formatted(stopReason)
				.getBytes(UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "application/json");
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
		judge = new Judge(ChatClient.builder(AnthropicChatModel.builder().options(options).build()), "claude-sonnet-5-6");
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	@Test
	void readsTheVerdictOfAnotherModel() {
		assertThat(ask().problems()).containsExactly("not in the sources: The price is invented.");
		assertThat(request.get()).contains("\"claude-sonnet-5-6\"", "json_schema", "It costs {5} dollars")
			.doesNotContain("claude-opus-5-6");
	}

	@Test
	void neverReadsAnInterruptedVerdict() {
		stopReason = "max_tokens";
		assertThatThrownBy(this::ask).hasMessageContaining("stopped early");
	}

	private Judge.Verdict ask() {
		return judge.judge("How much?", List.of(new Source(1, Kind.COURSE, "c", "Course", "P", "https://x.test", "Free", 1)),
				"It costs {5} dollars [1]");
	}

}
