package fr.portfolio.bloom.ask;

import java.util.List;

import fr.portfolio.bloom.search.Source;
import fr.portfolio.bloom.search.Source.Kind;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AskController.class)
class AskControllerTest {

	@Autowired
	MockMvc mvc;

	@MockitoBean
	Retriever retriever;

	@MockitoBean
	Writer writer;

	@Test
	void sendsSourcesThenTextThenEnd() throws Exception {
		given(retriever.retrieve("agents?"))
			.willReturn(List.of(new Source(1, Kind.COURSE, "c", "Agents Course", "HF", "https://x.test", "Free", 0.9)));
		given(writer.write(anyString(), any())).willReturn(Flux.just("Start ", "here [1]"));

		assertThat(ask("agents?")).containsSubsequence("event:sources", "Agents Course", "event:text", "Start ",
				"event:text", "here [1]", "event:end");
	}

	@Test
	void hidesErrorDetails() throws Exception {
		given(writer.write(anyString(), any())).willReturn(Flux.error(new IllegalStateException("secret key")));

		assertThat(ask("agents?")).contains("event:error").doesNotContain("secret key");
	}

	@Test
	void refusesAnEmptyQuestion() throws Exception {
		mvc.perform(post("/api/ask").contentType(MediaType.APPLICATION_JSON).content("{\"text\":\" \"}"))
			.andExpect(status().isBadRequest());
	}

	private String ask(String question) throws Exception {
		MvcResult start = mvc
			.perform(post("/api/ask").contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"" + question + "\"}"))
			.andReturn();
		return mvc.perform(asyncDispatch(start)).andReturn().getResponse().getContentAsString(UTF_8);
	}

}
