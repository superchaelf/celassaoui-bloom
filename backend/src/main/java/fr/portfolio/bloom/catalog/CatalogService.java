package fr.portfolio.bloom.catalog;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import fr.portfolio.bloom.search.SemanticSearch;
import fr.portfolio.bloom.search.Source.Kind;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** The hand-checked list in catalog.json. At startup, only the entries that changed are indexed again. */
@Service
public class CatalogService implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(CatalogService.class);

	private final List<CatalogItem> items;

	private final SemanticSearch search;

	private final JdbcClient jdbc;

	CatalogService(@Value("classpath:catalog.json") Resource file, JsonMapper json, SemanticSearch search,
			JdbcClient jdbc) throws IOException {
		try (InputStream stream = file.getInputStream()) {
			this.items = json.readValue(stream, new TypeReference<List<CatalogItem>>() {
			});
		}
		this.search = search;
		this.jdbc = jdbc;
	}

	@Override
	public void run(ApplicationArguments args) {
		List<Document> documents = items.stream().map(CatalogService::document).toList();
		Set<String> obsolete = new HashSet<>(
				jdbc.sql("SELECT id::text FROM vector_store WHERE metadata->>'kind' <> 'NEWS'").query(String.class).list());
		List<Document> added = documents.stream().filter(d -> !obsolete.remove(d.getId())).toList();
		search.index(added);
		search.remove(List.copyOf(obsolete));
		log.info("Catalog: {} entries, {} indexed, {} removed", items.size(), added.size(), obsolete.size());
	}

	/** The vector id comes from the content: a modified entry gets a new one. */
	private static Document document(CatalogItem item) {
		String text = item.searchText();
		String content = String.join("|", item.id(), item.title(), item.provider(), item.url(), text);
		String vectorId = UUID.nameUUIDFromBytes(content.getBytes(StandardCharsets.UTF_8)).toString();
		return SemanticSearch.document(vectorId, item.kind(), item.id(), item.title(), item.provider(), item.url(), text);
	}

	public List<CatalogItem> all() {
		return items;
	}

	public Optional<CatalogItem> find(String id) {
		return items.stream().filter(item -> item.id().equals(id)).findFirst();
	}

	public List<CatalogItem> search(String query, Kind kind, int limit) {
		return search.search(query, kind, limit).stream().flatMap(source -> find(source.id()).stream()).toList();
	}

}
