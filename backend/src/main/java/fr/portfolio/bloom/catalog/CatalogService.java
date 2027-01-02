package fr.portfolio.bloom.catalog;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import fr.portfolio.bloom.search.HybridSearch;
import fr.portfolio.bloom.search.Source;
import fr.portfolio.bloom.search.Source.Kind;
import fr.portfolio.bloom.search.Words;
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

	private static final double CLEARLY_RELEVANT = 0.5;

	private final List<CatalogItem> items;

	private final HybridSearch search;

	private final JdbcClient jdbc;

	CatalogService(@Value("classpath:catalog.json") Resource file, JsonMapper json, HybridSearch search,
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
		return HybridSearch.document(vectorId, item.kind(), item.id(), item.title(), item.provider(), item.url(), text);
	}

	public List<CatalogItem> all() {
		return items;
	}

	public Optional<CatalogItem> find(String id) {
		return items.stream().filter(item -> item.id().equals(id)).findFirst();
	}

	/** For a question in plain words: "the cheapest AWS exam", "a free course for beginners". */
	public List<Source> sources(String question, Kind kind, int limit) {
		Criteria criteria = Criteria.in(question);
		if (criteria.none()) {
			return search.search(question, kind, limit);
		}
		if (Words.important(criteria.subject()).isEmpty()) {
			return everything(kind, criteria, limit); // only criteria, no subject
		}
		List<Source> found = search.search(criteria.subject(), kind, items.size());
		// Sorting by price must not bring a cheap but barely related entry to the top.
		double minimum = criteria.cheapestFirst() ? CLEARLY_RELEVANT : 0;
		Map<String, Source> byId = new LinkedHashMap<>();
		found.stream().filter(s -> s.score() >= minimum).forEach(s -> byId.put(s.id(), s));
		List<CatalogItem> relevant = byId.keySet().stream().flatMap(id -> find(id).stream()).toList();
		List<Source> closest = closest(relevant, criteria, limit).stream().map(item -> byId.get(item.id())).toList();
		// "For a manager who cannot code": what remains describes the person, not a subject to look for.
		return closest.isEmpty() && criteria.noCoding() ? everything(kind, criteria, limit) : closest;
	}

	private List<Source> everything(Kind kind, Criteria criteria, int limit) {
		return sorted(items.stream().filter(i -> i.kind() == kind), criteria).limit(limit)
			.map(CatalogService::source)
			.toList();
	}

	/** For the agent, which gives the level and the price as parameters rather than in the text. */
	public List<CatalogItem> search(String query, Kind kind, Criteria criteria, int limit) {
		List<CatalogItem> relevant = search.search(query, kind, items.size())
			.stream()
			.flatMap(s -> find(s.id()).stream())
			.toList();
		return closest(relevant, criteria, limit);
	}

	/** The budget is firm, the level is a preference: with no advanced course on a subject, show the others. */
	private static List<CatalogItem> closest(List<CatalogItem> relevant, Criteria criteria, int limit) {
		List<CatalogItem> matching = sorted(relevant.stream(), criteria).limit(limit).toList();
		return matching.isEmpty() && criteria.level() != null
				? sorted(relevant.stream(), criteria.withoutLevel()).limit(limit).toList() : matching;
	}

	private static Stream<CatalogItem> sorted(Stream<CatalogItem> found, Criteria criteria) {
		Stream<CatalogItem> matching = found.filter(criteria::accepts);
		return criteria.cheapestFirst() ? matching.sorted(
				Comparator.comparing(CatalogItem::priceUsd, Comparator.nullsLast(Comparator.naturalOrder()))) : matching;
	}

	private static Source source(CatalogItem item) {
		return new Source(0, item.kind(), item.id(), item.title(), item.provider(), item.url(), item.searchText(), 1);
	}

}
