package fr.portfolio.bloom.news;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class NewsRepository {

	private static final String COLUMNS = "id, title, url, source, language, summary, topic, published_at";

	private final JdbcClient jdbc;

	NewsRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** An edited article is indexed again; an unchanged one is left alone. */
	void save(Article a) {
		jdbc.sql("""
				INSERT INTO article (id, title, url, source, language, summary, topic, published_at)
				VALUES (:id, :title, :url, :source, :language, :summary, :topic, :publishedAt)
				ON CONFLICT (id) DO UPDATE
				SET title = excluded.title, summary = excluded.summary, topic = excluded.topic, indexed = false
				WHERE (article.title, article.summary, article.topic)
				    IS DISTINCT FROM (excluded.title, excluded.summary, excluded.topic)""")
			.param("id", a.id())
			.param("title", a.title())
			.param("url", a.url())
			.param("source", a.source())
			.param("language", a.language())
			.param("summary", a.summary())
			.param("topic", a.topic().name())
			.param("publishedAt", a.publishedAt())
			.update();
	}

	List<Article> latest(int limit) {
		return jdbc.sql("SELECT " + COLUMNS + " FROM article ORDER BY published_at DESC LIMIT :limit")
			.param("limit", limit)
			.query(Article.class)
			.list();
	}

	/** "AI in IT" only: general industry news is left out. */
	List<Article> latestForIt(int limit) {
		return jdbc
			.sql("SELECT " + COLUMNS
					+ " FROM article WHERE topic <> 'INDUSTRY' ORDER BY published_at DESC LIMIT :limit")
			.param("limit", limit)
			.query(Article.class)
			.list();
	}

	List<Article> latestAbout(Topic topic, int limit) {
		return jdbc
			.sql("SELECT " + COLUMNS + " FROM article WHERE topic = :topic ORDER BY published_at DESC LIMIT :limit")
			.param("topic", topic.name())
			.param("limit", limit)
			.query(Article.class)
			.list();
	}

	List<Article> latestMentioning(String words, int limit) {
		return jdbc
			.sql("SELECT " + COLUMNS + """
					 FROM article
					WHERE to_tsvector('english', title || ' ' || summary || ' ' || source) @@ plainto_tsquery('english', :words)
					ORDER BY published_at DESC LIMIT :limit""")
			.param("words", words)
			.param("limit", limit)
			.query(Article.class)
			.list();
	}

	List<Article> notIndexed() {
		return jdbc.sql("SELECT " + COLUMNS + " FROM article WHERE NOT indexed ORDER BY published_at DESC")
			.query(Article.class)
			.list();
	}

	void markIndexed(UUID id) {
		jdbc.sql("UPDATE article SET indexed = true WHERE id = :id").param("id", id).update();
	}

	List<String> olderThan(OffsetDateTime limit) {
		return jdbc.sql("SELECT id::text FROM article WHERE published_at < :limit")
			.param("limit", limit)
			.query(String.class)
			.list();
	}

	void deleteOlderThan(OffsetDateTime limit) {
		jdbc.sql("DELETE FROM article WHERE published_at < :limit").param("limit", limit).update();
	}

}
