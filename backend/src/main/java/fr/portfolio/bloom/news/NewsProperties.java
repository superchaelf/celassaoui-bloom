package fr.portfolio.bloom.news;

import java.net.URI;
import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Add or remove a source in application.yaml: no code to change. */
@ConfigurationProperties("bloom.news")
record NewsProperties(int keepDays, int maxPerFeed, Duration refreshEvery, List<Feed> feeds) {

	/**
	 * onlyAi: false for a blog that also covers other subjects; its articles are kept only if they mention AI.
	 * defaultTopic: where an article goes when no keyword matches. A technical blog is never
	 * "industry" news.
	 */
	record Feed(String name, URI url, String language, Topic defaultTopic, boolean onlyAi) {
	}

}
