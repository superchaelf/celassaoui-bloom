package fr.portfolio.bloom.ask;

import java.util.List;

import fr.portfolio.bloom.search.Source;
import reactor.core.publisher.Flux;

/** The "G" of RAG: writes an answer from the sources, piece by piece. */
interface Writer {

	Flux<String> write(String question, List<Source> sources);

}
