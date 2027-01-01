package fr.portfolio.bloom.search;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import fr.portfolio.bloom.search.Source.Kind;

import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** The "R" of RAG: one index for news, courses and certifications, searched by meaning. */
@Service
public class SemanticSearch {

	private final VectorStore vectorStore;

	private final double minimumScore;

	public SemanticSearch(VectorStore vectorStore, @Value("${bloom.search.minimum-score}") double minimumScore) {
		this.vectorStore = vectorStore;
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
		List<Document> documents = vectorStore.similaritySearch(SearchRequest.builder()
			.query(question)
			.topK(limit)
			.similarityThreshold(minimumScore)
			.filterExpression(new FilterExpressionBuilder().eq("kind", kind.name()).build())
			.build());
		List<Source> sources = new ArrayList<>();
		for (Document document : documents) {
			Map<String, Object> data = document.getMetadata();
			String text = document.getText();
			sources.add(new Source(sources.size() + 1, kind, (String) data.get("id"), (String) data.get("title"),
					(String) data.get("publisher"), (String) data.get("url"), text.substring(text.indexOf('\n') + 1),
					document.getScore()));
		}
		return sources;
	}

}
