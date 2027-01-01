package fr.portfolio.bloom.ask;

import java.util.List;
import java.util.stream.Collectors;

import fr.portfolio.bloom.search.Source;
import reactor.core.publisher.Flux;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Without an API key: the real search results, listed without generative AI. */
@Component
@Profile("!claude")
class DemoWriter implements Writer {

	@Override
	public Flux<String> write(String question, List<Source> sources) {
		if (sources.isEmpty()) {
			return Flux.just("I found nothing about this in the news, courses or certifications I follow.");
		}
		return Flux.just("Demo mode (no generative AI). Closest results to your question:\n\n",
				sources.stream()
					.map(s -> "• %s, %s [%d]".formatted(s.title(), s.publisher(), s.number()))
					.collect(Collectors.joining("\n")));
	}

}
