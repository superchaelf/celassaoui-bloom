package fr.portfolio.bloom.news;

import java.net.URI;

import com.rometools.rome.io.FeedException;
import fr.portfolio.bloom.news.NewsProperties.Feed;
import org.junit.jupiter.api.Test;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FeedReaderTest {

	private static final Feed FEED = new Feed("Test", URI.create("https://example.com/rss"), "en", Topic.INDUSTRY, true);

	private final FeedReader reader = new FeedReader();

	@Test
	void readsPlainTextAndStableIds() throws Exception {
		String xml = rss("https://example.com/a", "New coding agent", "&lt;p&gt;Tom &amp;amp; co&lt;script&gt;x()&lt;/script&gt;&lt;/p&gt;");

		var first = reader.parse(FEED, xml.getBytes(UTF_8));
		var second = reader.parse(FEED, xml.getBytes(UTF_8));

		assertThat(first).singleElement().satisfies(a -> {
			assertThat(a.summary()).isEqualTo("Tom & co");
			assertThat(a.topic()).isEqualTo(Topic.AGENTS);
		});
		assertThat(second).isEqualTo(first);
	}

	@Test
	void dropsLinksThatAreNotWebAddresses() throws Exception {
		assertThat(reader.parse(FEED, rss("javascript:alert(1)", "Title", "x").getBytes(UTF_8))).isEmpty();
	}

	@Test
	void keepsOnlyAiArticlesFromAGeneralBlog() throws Exception {
		Feed general = new Feed("Test", FEED.url(), "en", Topic.CLOUD, false);
		assertThat(reader.parse(general, rss("https://example.com/a", "Cheaper storage", "Email us").getBytes(UTF_8))).isEmpty();
		assertThat(reader.parse(general, rss("https://example.com/a", "Cheaper AI", "x").getBytes(UTF_8))).hasSize(1);
	}

	@Test
	void refusesExternalEntities() {
		String xml = "<!DOCTYPE r [<!ENTITY e SYSTEM \"file:///etc/hosts\">]>" + rss("https://example.com/a", "&e;", "x");
		assertThatThrownBy(() -> reader.parse(FEED, xml.getBytes(UTF_8))).isInstanceOf(FeedException.class);
	}

	@Test
	void sortsByTopicOnWholeWords() {
		assertThat(Topic.of("Prompt injection in agents", "", Topic.INDUSTRY)).isEqualTo(Topic.SECURITY);
		assertThat(Topic.of("GPT-5.6 Luna released", "", Topic.INDUSTRY)).isEqualTo(Topic.MODELS);
		assertThat(Topic.of("Une faille de sécurité", "", Topic.INDUSTRY)).isEqualTo(Topic.SECURITY);
		assertThat(Topic.of("A capital story", "Rapid growth", Topic.INDUSTRY)).isEqualTo(Topic.INDUSTRY);
		assertThat(Topic.of("Faster on laptops", "", Topic.MODELS)).isEqualTo(Topic.MODELS);
	}

	private static String rss(String link, String title, String description) {
		return """
				<rss version="2.0"><channel><title>t</title><link>https://example.com</link><description>d</description>
				<item><title>%s</title><link>%s</link><description>%s</description>
				<pubDate>Thu, 31 Dec 2026 10:00:00 GMT</pubDate></item></channel></rss>""".formatted(title, link, description);
	}

}
