package fr.portfolio.bloom.ask;

import java.util.List;

import fr.portfolio.bloom.search.Source;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Flux;

import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AskController {

	private static final Logger log = LoggerFactory.getLogger(AskController.class);

	private final Retriever retriever;

	private final Writer writer;

	AskController(Retriever retriever, Writer writer) {
		this.retriever = retriever;
		this.writer = writer;
	}

	/** Event stream: "sources", then several "text", then "end" (or "error"). */
	@PostMapping(path = "/api/ask", consumes = MediaType.APPLICATION_JSON_VALUE,
			produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	Flux<ServerSentEvent<Object>> ask(@Valid @RequestBody Question question) {
		List<Source> sources = retriever.retrieve(question.text());
		return Flux.concat(Flux.just(event("sources", sources)),
				writer.write(question.text(), sources).map(text -> event("text", new Piece(text))),
				Flux.just(event("end", new Piece(""))))
			.onErrorResume(error -> {
				log.error("Answer failed", error); // the detail stays in the log
				return Flux.just(event("error", new Piece("The answer could not be written. Please try again.")));
			});
	}

	private static ServerSentEvent<Object> event(String type, Object data) {
		return ServerSentEvent.builder(data).event(type).build();
	}

	record Question(@NotBlank @Size(max = 1000) String text) {
	}

	record Piece(String text) {
	}

}
