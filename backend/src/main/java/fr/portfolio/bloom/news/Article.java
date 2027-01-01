package fr.portfolio.bloom.news;

import java.time.OffsetDateTime;
import java.util.UUID;

public record Article(UUID id, String title, String url, String source, String language, String summary, Topic topic,
		OffsetDateTime publishedAt) {
}
