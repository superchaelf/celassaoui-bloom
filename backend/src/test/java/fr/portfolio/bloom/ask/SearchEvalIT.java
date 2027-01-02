package fr.portfolio.bloom.ask;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;

import fr.portfolio.bloom.search.HybridSearch;
import fr.portfolio.bloom.search.Source;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Asks the 50 questions of eval/questions.json to the real search and fails if the score drops. The details are in
 * target/eval/search.md. No generative AI, so no cost. Like BloomIT, it needs a throwaway database.
 */
@EnabledIfEnvironmentVariable(named = "BLOOM_IT", matches = "true")
@SpringBootTest(properties = "bloom.news.feeds=")
class SearchEvalIT {

	// Score of January 2, 2027: 50 passed, recall 1, 7 of 7 off-topic questions rejected. The small margin is for processors
	// that round the compressed models differently. Raise these after an improvement, never lower them to pass.
	private static final int MINIMUM_PASSED = 48;

	private static final double MINIMUM_RECALL = 0.96;

	private static final int MINIMUM_REJECTED = 6;

	@Autowired
	Retriever retriever;

	@Autowired
	HybridSearch search;

	@Autowired
	JdbcClient jdbc;

	@Test
	void findsTheExpectedSources() throws Exception {
		EvalNews news = new EvalNews(jdbc, search);
		news.install();
		List<SearchScore> scores = new ArrayList<>();
		try {
			Function<String, String> names = news.names();
			for (EvalCase question : EvalCase.all()) {
				List<String> found = retriever.retrieve(question.question()).stream().map(Source::id).map(names).toList();
				scores.add(SearchScore.of(question, found));
			}
		}
		finally {
			news.remove();
		}
		List<SearchScore> onTopic = scores.stream().filter(s -> !s.question().shouldFindNothing()).toList();
		List<SearchScore> offTopic = scores.stream().filter(s -> s.question().shouldFindNothing()).toList();
		double recall = average(onTopic, SearchScore::recall);
		double rank = average(onTopic, SearchScore::reciprocalRank);
		long passed = scores.stream().filter(SearchScore::passes).count();
		long rejected = offTopic.stream().filter(SearchScore::passes).count();

		String report = report(scores, passed, recall, rank);
		Files.createDirectories(Path.of("target/eval"));
		Files.writeString(Path.of("target/eval/search.md"), report);
		System.out.println(report);

		assertThat(passed).as("questions that pass").isGreaterThanOrEqualTo(MINIMUM_PASSED);
		assertThat(recall).as("recall").isGreaterThanOrEqualTo(MINIMUM_RECALL);
		assertThat(rejected).as("off-topic questions rejected").isGreaterThanOrEqualTo(MINIMUM_REJECTED);
	}

	private static double average(List<SearchScore> scores, ToDoubleFunction<SearchScore> value) {
		return scores.stream().mapToDouble(value).average().orElseThrow();
	}

	private static String report(List<SearchScore> scores, long passed, double recall, double rank) {
		StringBuilder text = new StringBuilder("# Search score\n\n");
		text.append("**%d of %d questions pass.** Expected sources found: %.0f%%. Mean reciprocal rank: %.2f.%n%n"
			.formatted(passed, scores.size(), 100 * recall, rank));
		text.append("| Group | Pass |\n|---|---|\n");
		Map<String, List<SearchScore>> groups = scores.stream()
			.collect(Collectors.groupingBy(s -> s.question().group(), LinkedHashMap::new, Collectors.toList()));
		groups.forEach((group, list) -> text
			.append("| %s | %d of %d |%n".formatted(group, list.stream().filter(SearchScore::passes).count(), list.size())));
		text.append("\n## Questions that fail\n\n| Question | Problem | Found |\n|---|---|---|\n");
		scores.stream()
			.filter(s -> !s.passes())
			.forEach(s -> text.append("| %s | %s | %s |%n".formatted(s.question().question(),
					String.join("; ", s.problems()), String.join(", ", s.found()))));
		return text.toString();
	}

}
