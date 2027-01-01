package fr.portfolio.bloom.search;

import java.util.List;

import fr.portfolio.bloom.search.HybridSearch.Candidate;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HybridSearchTest {

	@Test
	void prefersWhatBothSearchesFound() {
		assertThat(HybridSearch.merge(List.of(text("a"), text("b")), List.of(text("c"), text("b"))))
			.extracting(Candidate::id)
			.containsExactly("b", "a", "c");
	}

	@Test
	void keepsTheWordsThatMatter() {
		assertThat(Words.important("What's the latest news about OpenAI?")).isEqualTo("openai");
		assertThat(Words.important("Quelle certification pour l’IA sur Azure (AI-103) ?")).isEqualTo("azure ai-103");
		assertThat(Words.important("What's new this week?")).isEmpty();
	}

	private static Candidate text(String id) {
		return new Candidate(id, id, "P", "https://x.test", id, false);
	}

}
