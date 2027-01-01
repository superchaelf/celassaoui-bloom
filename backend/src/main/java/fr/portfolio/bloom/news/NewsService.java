package fr.portfolio.bloom.news;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

import fr.portfolio.bloom.news.NewsProperties.Feed;
import fr.portfolio.bloom.search.HybridSearch;
import fr.portfolio.bloom.search.Source;
import fr.portfolio.bloom.search.Source.Kind;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class NewsService {

	private static final Logger log = LoggerFactory.getLogger(NewsService.class);

	private static final Duration MINIMUM_INTERVAL = Duration.ofMinutes(2);

	private final NewsProperties properties;

	private final FeedReader reader;

	private final NewsRepository articles;

	private final HybridSearch search;

	private final ExecutorService downloads = Executors.newFixedThreadPool(4);

	private final Map<String, FeedStatus> statuses = new ConcurrentHashMap<>();

	private final ReentrantLock refreshing = new ReentrantLock();

	private volatile Instant lastRefresh = Instant.EPOCH;

	NewsService(NewsProperties properties, FeedReader reader, NewsRepository articles, HybridSearch search) {
		this.properties = properties;
		this.reader = reader;
		this.articles = articles;
		this.search = search;
	}

	/** Every five minutes, but only for the sources that are due: one hour old, or unreachable last time. */
	@Scheduled(fixedDelay = 5, timeUnit = TimeUnit.MINUTES)
	void scheduledRefresh() {
		Instant old = Instant.now().minus(properties.refreshEvery());
		refresh(properties.feeds().stream().filter(feed -> {
			FeedStatus status = statuses.get(feed.name());
			return status == null || !status.available() || status.checkedAt().isBefore(old);
		}).toList());
	}

	/** On request: every source, but at most once every two minutes, to be polite to them. */
	void refreshAll() {
		if (lastRefresh.plus(MINIMUM_INTERVAL).isBefore(Instant.now())) {
			refresh(properties.feeds());
		}
	}

	private void refresh(List<Feed> feeds) {
		if (feeds.isEmpty() || !refreshing.tryLock()) {
			return;
		}
		try {
			OffsetDateTime limit = OffsetDateTime.now().minusDays(properties.keepDays());
			List<Future<List<Article>>> results = new ArrayList<>();
			for (Feed feed : feeds) {
				results.add(downloads.submit(() -> download(feed, limit)));
			}
			for (Future<List<Article>> result : results) {
				result.get().forEach(articles::save);
			}
			lastRefresh = Instant.now();
			search.remove(articles.olderThan(limit));
			articles.deleteOlderThan(limit);
			indexNewArticles();
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		catch (Exception e) {
			log.error("News refresh failed", e);
		}
		finally {
			refreshing.unlock();
		}
	}

	/** A source that is down never blocks the others: its older articles stay, and the page says so. */
	private List<Article> download(Feed feed, OffsetDateTime limit) {
		try {
			List<Article> recent = read(feed)
				.stream()
				.filter(a -> a.publishedAt().isAfter(limit) && a.publishedAt().isBefore(OffsetDateTime.now().plusDays(1)))
				.sorted(Comparator.comparing(Article::publishedAt).reversed())
				.limit(properties.maxPerFeed())
				.toList();
			statuses.put(feed.name(), new FeedStatus(feed.name(), true, Instant.now()));
			return recent;
		}
		catch (Exception e) {
			log.warn("Source unavailable: {} ({})", feed.name(), e.toString());
			statuses.put(feed.name(), new FeedStatus(feed.name(), false, Instant.now()));
			return List.of();
		}
	}

	/** One more try after a network failure: most are brief. */
	private List<Article> read(Feed feed) throws Exception {
		try {
			return reader.read(feed);
		}
		catch (IOException e) {
			Thread.sleep(2000);
			return reader.read(feed);
		}
	}

	private void indexNewArticles() {
		List<Article> pending = articles.notIndexed();
		for (Article a : pending) {
			search.index(List.of(HybridSearch.document(a.id().toString(), Kind.NEWS, a.id().toString(), a.title(),
					a.source(), a.url(), a.publishedAt().toLocalDate() + ". " + a.summary())));
			articles.markIndexed(a.id());
		}
		log.info("News: {} articles indexed", pending.size());
	}

	News news() {
		List<FeedStatus> sources = properties.feeds()
			.stream()
			.map(feed -> statuses.getOrDefault(feed.name(), new FeedStatus(feed.name(), true, null)))
			.toList();
		return new News(articles.latest(300), sources, lastRefresh.equals(Instant.EPOCH) ? null : lastRefresh);
	}

	/** The newest "AI in IT" headlines, as numbered sources. */
	public List<Source> headlines(int limit) {
		return sources(articles.latestForIt(limit));
	}

	public List<Source> headlines(Topic topic, int limit) {
		return sources(articles.latestAbout(topic, limit));
	}

	/** The newest articles that hold all these words, or come from a source with that name. */
	public List<Source> mentioning(String words, int limit) {
		return sources(articles.latestMentioning(words, limit));
	}

	private static List<Source> sources(List<Article> latest) {
		List<Source> sources = new ArrayList<>();
		for (Article a : latest) {
			sources.add(new Source(sources.size() + 1, Kind.NEWS, a.id().toString(), a.title(), a.source(), a.url(),
					a.publishedAt().toLocalDate() + ". " + a.summary(), 1));
		}
		return sources;
	}

	@PreDestroy
	void stop() {
		downloads.shutdownNow();
	}

	record FeedStatus(String name, boolean available, Instant checkedAt) {
	}

	record News(List<Article> articles, List<FeedStatus> sources, Instant refreshedAt) {
	}

}
