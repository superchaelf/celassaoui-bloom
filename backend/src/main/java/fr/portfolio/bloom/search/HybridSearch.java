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

	/** Settles near ties: the reranker alone cannot tell which word of the question matters most. */
	private static final double WORDS_WEIGHT = 0.2;

	private static final double EVERY_WORD = 0.999;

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
		Map<String, Double> words = new HashMap<>();
		byWords.forEach(c -> words.put(c.id(), c.words()));
		List<Source> sources = merge(byMeaning, byWords).stream()
			.map(c -> c.toSource(kind, reranker.score(question, c.content())))
			// The reranker underrates headlines. One that holds every important word of the question is kept anyway.
			.filter(s -> s.score() >= minimumScore
					|| words.getOrDefault(s.id(), 0.0) > EVERY_WORD)
			.sorted(Comparator.comparingDouble((Source s) -> s.score() + WORDS_WEIGHT * words.getOrDefault(s.id(), 0.0))
				.reversed())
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
						(String) data.get("url"), document.getText(), 0);
			}).toList();
	}

	/**
	 * Any word is enough to be found, but a rare one counts more: in "agents in Java", almost every course is about
	 * agents and only one is about Java. No index: a few hundred rows.
	 */
	private List<Candidate> byWords(String question, Kind kind) {
		String words = Words.important(question);
		if (words.isEmpty()) {
			return List.of();
		}
		return jdbc.sql("""
				WITH entry AS MATERIALIZED (
				    SELECT metadata, content,
				           to_tsvector('english', content || ' ' || (metadata->>'publisher')) AS terms
				    FROM vector_store WHERE metadata->>'kind' = :kind
				), word AS (
				    SELECT query, ln(1 + (SELECT count(*) FROM entry)::float
				                         / (1 + (SELECT count(*) FROM entry WHERE terms @@ query))) AS weight
				    FROM (SELECT plainto_tsquery('english', w) AS query FROM unnest(string_to_array(:words, ' ')) AS w) AS q
				    WHERE numnode(query) > 0
				)
				SELECT metadata->>'id' AS id, metadata->>'title' AS title, metadata->>'publisher' AS publisher,
				       metadata->>'url' AS url, content,
				       sum(weight) FILTER (WHERE terms @@ query) / sum(weight) AS words
				FROM entry, word
				GROUP BY metadata, content
				HAVING bool_or(terms @@ query)
				ORDER BY words DESC, id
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

	/** @param words share of the important words of the question it holds, from 0 to 1, rare words counting more */
	record Candidate(String id, String title, String publisher, String url, String content, double words) {

		Source toSource(Kind kind, double score) {
			return new Source(0, kind, id, title, publisher, url, content.substring(content.indexOf('\n') + 1), score);
		}

	}

}
