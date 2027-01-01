package fr.portfolio.bloom.ask;

import java.util.List;

import fr.portfolio.bloom.news.NewsService;
import fr.portfolio.bloom.news.Topic;
import fr.portfolio.bloom.search.SemanticSearch;
import fr.portfolio.bloom.search.Source;
import fr.portfolio.bloom.search.Source.Kind;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class RetrieverTest {

	private final SemanticSearch search = mock();

	private final NewsService news = mock();

	private final Retriever retriever = new Retriever(search, news);

	@Test
	void answersWhatIsNewWithTheNewestArticlesOfTheTopicWithoutDuplicates() {
		given(news.headlines(eq(Topic.SECURITY), anyInt())).willReturn(List.of(source("a"), source("b")));
		given(search.search(anyString(), eq(Kind.NEWS), anyInt())).willReturn(List.of(source("b"), source("c")));

		List<Source> sources = retriever.retrieve("Quelles sont les dernières actualités sur la sécurité de l’IA ?");

		assertThat(sources).extracting(Source::id).containsExactly("a", "b", "c");
		assertThat(sources).extracting(Source::number).containsExactly(1, 2, 3);
	}

	@Test
	void looksOnlyAmongCertificationsWhenAskedForOne() {
		given(search.search(anyString(), any(), anyInt())).willReturn(List.of(source("news")));
		given(search.search(anyString(), eq(Kind.CERTIFICATION), anyInt())).willReturn(List.of(source("exam")));

		assertThat(retriever.retrieve("Best certification for Azure?")).extracting(Source::id).containsExactly("exam");
	}

	private static Source source(String id) {
		return new Source(1, Kind.NEWS, id, id, "P", "https://x.test", "", 0.9);
	}

}
