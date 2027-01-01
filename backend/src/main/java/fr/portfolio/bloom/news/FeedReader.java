package fr.portfolio.bloom.news;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpClient.Redirect;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.rometools.rome.feed.synd.SyndEntry;
import com.rometools.rome.io.FeedException;
import com.rometools.rome.io.SyndFeedInput;
import com.rometools.rome.io.XmlReader;
import fr.portfolio.bloom.news.NewsProperties.Feed;

import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/** Downloads and reads one RSS or Atom feed. Feed content is untrusted: it is reduced to plain text. */
@Component
class FeedReader {

	private static final int MAX_BYTES = 10_000_000;

	private static final int MAX_SUMMARY = 320;

	private final HttpClient http = HttpClient.newBuilder()
		.followRedirects(Redirect.NORMAL)
		.connectTimeout(Duration.ofSeconds(10))
		.build();

	List<Article> read(Feed feed) throws IOException, InterruptedException, FeedException {
		HttpRequest request = HttpRequest.newBuilder(feed.url())
			.timeout(Duration.ofSeconds(25))
			.header("User-Agent", "Mozilla/5.0 (compatible; RSS reader)")
			.build();
		HttpResponse<InputStream> response = http.send(request, BodyHandlers.ofInputStream());
		try (InputStream body = response.body()) {
			if (response.statusCode() != 200) {
				throw new IOException("HTTP " + response.statusCode());
			}
			byte[] bytes = body.readNBytes(MAX_BYTES + 1);
			if (bytes.length > MAX_BYTES) {
				throw new IOException("Feed is too large");
			}
			return parse(feed, bytes);
		}
	}

	List<Article> parse(Feed feed, byte[] xml) throws IOException, FeedException {
		List<Article> articles = new ArrayList<>();
		SyndFeedInput input = new SyndFeedInput(); // refuses DOCTYPE by default, so no XXE
		for (SyndEntry entry : input.build(new XmlReader(new ByteArrayInputStream(xml))).getEntries()) {
			Date date = entry.getPublishedDate() != null ? entry.getPublishedDate() : entry.getUpdatedDate();
			Optional<String> url = webAddress(entry.getLink());
			String title = plainText(entry.getTitle(), 300);
			if (date == null || url.isEmpty() || title.isEmpty()) {
				continue;
			}
			String html = entry.getDescription() != null ? entry.getDescription().getValue()
					: entry.getContents().isEmpty() ? "" : entry.getContents().get(0).getValue();
			String summary = plainText(html, MAX_SUMMARY);
			if (!feed.onlyAi() && !Topic.mentionsAi(title + " " + summary)) {
				continue;
			}
			// Same address, same id: reading a feed again never creates duplicates.
			UUID id = UUID.nameUUIDFromBytes(url.get().getBytes(StandardCharsets.UTF_8));
			articles.add(new Article(id, title, url.get(), feed.name(), feed.language(), summary,
					Topic.of(title, summary, feed.defaultTopic()), date.toInstant().atOffset(ZoneOffset.UTC)));
		}
		return articles;
	}

	/** Only http(s) links are kept: a "javascript:" link must never reach the page. */
	private static Optional<String> webAddress(String link) {
		try {
			URI uri = URI.create(link.strip());
			boolean web = "https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme());
			return web && uri.getHost() != null ? Optional.of(uri.toString()) : Optional.empty();
		}
		catch (IllegalArgumentException | NullPointerException e) {
			return Optional.empty();
		}
	}

	static String plainText(String html, int maximum) {
		if (html == null) {
			return "";
		}
		String text = HtmlUtils.htmlUnescape(html.replaceAll("(?s)<(script|style)\\b.*?</\\1>", " ").replaceAll("<[^>]*>", " "))
			.replaceAll("[\\s\\u00a0]+", " ")
			.replaceAll(" ([.,;:!?])(?= |$)", "$1")
			.strip();
		if (text.length() <= maximum) {
			return text;
		}
		int cut = text.lastIndexOf(' ', maximum);
		return text.substring(0, cut > 0 ? cut : maximum) + "…";
	}

}
