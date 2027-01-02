package fr.portfolio.bloom.ask;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import fr.portfolio.bloom.news.Topic;
import fr.portfolio.bloom.search.HybridSearch;
import fr.portfolio.bloom.search.Source.Kind;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.jdbc.core.simple.JdbcClient;

/** Replaces the live news with the invented articles of eval/news.json: a score must not change with the day's news. */
class EvalNews {

	private static final String SOURCE = "Test Wire";

	private final JdbcClient jdbc;

	private final HybridSearch search;

	private final List<Item> items;

	EvalNews(JdbcClient jdbc, HybridSearch search) throws IOException {
		this.jdbc = jdbc;
		this.search = search;
		try (InputStream stream = EvalNews.class.getResourceAsStream("/eval/news.json")) {
			this.items = JsonMapper.shared().readValue(stream, File.class).articles();
		}
	}

	void install() {
		remove();
		for (Item item : items) {
			OffsetDateTime date = OffsetDateTime.now().minusDays(item.daysAgo());
			String url = "https://news.test/" + item.id();
			jdbc.sql("""
					INSERT INTO article (id, title, url, source, language, summary, topic, published_at, indexed)
					VALUES (:id, :title, :url, :source, :language, :summary, :topic, :date, true)""")
				.param("id", item.uuid())
				.param("title", item.title())
				.param("url", url)
				.param("source", SOURCE)
				.param("language", item.language())
				.param("summary", item.summary())
				.param("topic", Topic.of(item.title(), item.summary(), Topic.INDUSTRY).name())
				.param("date", date)
				.update();
			String id = item.uuid().toString();
			search.index(List.of(HybridSearch.document(id, Kind.NEWS, id, item.title(), SOURCE, url,
					date.toLocalDate() + ". " + item.summary())));
		}
	}

	void remove() {
		jdbc.sql("DELETE FROM article").update();
		jdbc.sql("DELETE FROM vector_store WHERE metadata->>'kind' = 'NEWS'").update();
	}

	/** Gives an article its readable name back; the id of a course or a certification is already readable. */
	Function<String, String> names() {
		Map<String, String> names = items.stream().collect(Collectors.toMap(i -> i.uuid().toString(), Item::id));
		return id -> names.getOrDefault(id, id);
	}

	record File(String about, List<Item> articles) {
	}

	record Item(String id, int daysAgo, String language, String title, String summary) {

		UUID uuid() {
			return UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8));
		}

	}

}
