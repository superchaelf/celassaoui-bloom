package fr.portfolio.bloom.search;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import fr.portfolio.bloom.search.Source.Kind;

import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * The "R" of RAG: one index for news, courses and certifications, searched in three steps.
 * <ol>
 * <li>By meaning (vectors) and by words (PostgreSQL full text): meaning misses names, words miss synonyms.
 * <li>The two lists are merged by rank, as their scores cannot be compared.
 * <li>The reranker reads the best candidates, sorts them and rejects what does not answer the question.
 * </ol>
 */
@Service
public class HybridSearch {

	/** Each candidate costs the reranker about 25 ms on an older laptop. */
	private static final int CANDIDATES = 12;

	/** The usual constant of reciprocal rank fusion: being first in one list does not crush the other list. */
	private static final int RANK_CONSTANT = 60;

	private final VectorStore vectorStore;

	private final JdbcClient jdbc;

	private final Reranker reranker;

	private final double minimumScore;

	HybridSearch(VectorStore vectorStore, JdbcClient jdbc, Reranker reranker,
			@Value("${bloom.search.minimum-score}") double minimumScore) {
		this.vectorStore = vectorStore;
		this.jdbc = jdbc;
		this.reranker = reranker;
		this.minimumScore = minimumScore;
	}

	public static Document document(String vectorId, Kind kind, String id, String title, String publisher, String url,
			String text) {
		return new Document(vectorId, title + "\n" + text, Map.of("kind", kind.name(), "id", id, "title", title,
				"publisher", publisher, "url", url));
	}

	public void index(List<Document> documents) {
		if (!documents.isEmpty()) {
			vectorStore.add(documents);
		}
	}

	public void remove(List<String> vectorIds) {
		if (!vectorIds.isEmpty()) {
			vectorStore.delete(vectorIds);
		}
	}

	public List<Source> search(String question, Kind kind, int limit) {
		List<Candidate> byMeaning = byMeaning(question, kind);
		List<Candidate> byWords = byWords(question, kind);
		List<Source> sources = merge(byMeaning, byWords).stream()
			.map(c -> c.toSource(kind, reranker.score(question, c.content())))
			// The reranker underrates headlines. One that holds every important word of the question is kept anyway.
			.filter(s -> s.score() >= minimumScore
					|| byWords.stream().anyMatch(c -> c.hasEveryWord() && c.id().equals(s.id())))
			.sorted(Comparator.comparingDouble(Source::score).reversed())
			.limit(limit)
			.toList();
		List<Source> numbered = new ArrayList<>();
		for (Source source : sources) {
			numbered.add(source.withNumber(numbered.size() + 1));
		}
		return numbered;
	}

	private List<Candidate> byMeaning(String question, Kind kind) {
		return vectorStore.similaritySearch(SearchRequest.builder()
			.query(question)
			.topK(CANDIDATES)
			.filterExpression(new FilterExpressionBuilder().eq("kind", kind.name()).build())
			.build()).stream().map(document -> {
				Map<String, Object> data = document.getMetadata();
				return new Candidate((String) data.get("id"), (String) data.get("title"), (String) data.get("publisher"),
						(String) data.get("url"), document.getText(), false);
			}).toList();
	}

	/** Any word is enough to be found; texts with every word come first. No index: a few hundred rows. */
	private List<Candidate> byWords(String question, Kind kind) {
		String words = Words.important(question);
		if (words.isEmpty()) {
			return List.of();
		}
		return jdbc.sql("""
				WITH query AS (
				    SELECT plainto_tsquery('english', :words) AS every,
				           regexp_replace(plainto_tsquery('english', :words)::text, ' (&|<[-0-9]+>) ', ' | ', 'g')::tsquery AS any_word
				), entry AS (
				    SELECT metadata, content,
				           to_tsvector('english', content || ' ' || (metadata->>'publisher')) AS terms
				    FROM vector_store WHERE metadata->>'kind' = :kind
				)
				SELECT metadata->>'id' AS id, metadata->>'title' AS title, metadata->>'publisher' AS publisher,
				       metadata->>'url' AS url, content, terms @@ every AS has_every_word
				FROM entry, query
				WHERE terms @@ any_word
				ORDER BY has_every_word DESC, ts_rank(terms, any_word) DESC, id
				LIMIT :limit""")
			.param("words", words)
			.param("kind", kind.name())
			.param("limit", CANDIDATES)
			.query(Candidate.class)
			.list();
	}

	/** Reciprocal rank fusion: a text well placed in both lists beats a text well placed in only one. */
	static List<Candidate> merge(List<Candidate> first, List<Candidate> second) {
		Map<String, Candidate> candidates = new LinkedHashMap<>();
		Map<String, Double> points = new HashMap<>();
		for (List<Candidate> list : List.of(first, second)) {
			for (int rank = 0; rank < list.size(); rank++) {
				Candidate candidate = list.get(rank);
				candidates.putIfAbsent(candidate.id(), candidate);
				points.merge(candidate.id(), 1.0 / (RANK_CONSTANT + rank + 1), Double::sum);
			}
		}
		return candidates.values()
			.stream()
			.sorted(Comparator.comparingDouble((Candidate c) -> points.get(c.id())).reversed())
			.limit(CANDIDATES)
			.toList();
	}

	record Candidate(String id, String title, String publisher, String url, String content, boolean hasEveryWord) {

		Source toSource(Kind kind, double score) {
			return new Source(0, kind, id, title, publisher, url, content.substring(content.indexOf('\n') + 1), score);
		}

	}

}
