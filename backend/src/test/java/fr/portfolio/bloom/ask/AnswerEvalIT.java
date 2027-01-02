package fr.portfolio.bloom.ask;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Predicate;

import fr.portfolio.bloom.ask.Judge.Verdict;
import fr.portfolio.bloom.search.HybridSearch;
import fr.portfolio.bloom.search.Source;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Scores the answers Claude really writes to the 50 questions. It costs money, so it only runs on request (see README),
 * never in CI. Details in target/eval/answers.md, and every answer with its sources in target/eval/answers.json.
 */
@EnabledIfEnvironmentVariable(named = "BLOOM_EVAL_ANSWERS", matches = "true")
@SpringBootTest(properties = "bloom.news.feeds=")
class AnswerEvalIT {

	@Autowired
	Retriever retriever;

	@Autowired
	Writer writer;

	@Autowired
	ChatClient.Builder judgeClient;

	@Autowired
	HybridSearch search;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	MeterRegistry meters;

	@Test
	void scoresTheAnswers(@Value("${spring.ai.anthropic.chat.model}") String model,
			@Value("${JUDGE_MODEL:claude-sonnet-5-6}") String judgeModel) throws Exception {
		assertThat(judgeModel).as("a model must not judge its own answers").isNotEqualTo(model);
		Judge judge = new Judge(judgeClient, judgeModel);
		ExecutorService calls = Executors.newFixedThreadPool(4);
		EvalNews news = new EvalNews(jdbc, search);
		news.install();
		List<Result> results = new ArrayList<>();
		try {
			List<Future<Result>> pending = new ArrayList<>();
			for (EvalCase question : EvalCase.all()) {
				List<Source> sources = retriever.retrieve(question.question());
				List<String> found = sources.stream().map(Source::id).map(news.names()).toList();
				pending.add(calls.submit(() -> score(question, sources, found, judge)));
			}
			for (Future<Result> result : pending) {
				results.add(result.get());
			}
		}
		finally {
			calls.shutdownNow();
			news.remove();
		}
		String report = report(results, model, judgeModel);
		Files.createDirectories(Path.of("target/eval"));
		Files.writeString(Path.of("target/eval/answers.md"), report);
		Files.writeString(Path.of("target/eval/answers.json"),
				JsonMapper.shared().writerWithDefaultPrettyPrinter().writeValueAsString(results));
		System.out.println(report);

		// No minimum score until a first real run gives one. A run full of network errors, though, measures nothing.
		assertThat(results.stream().filter(r -> r.error() != null).count()).as("calls that failed").isLessThanOrEqualTo(2);
	}

	private Result score(EvalCase question, List<Source> sources, List<String> found, Judge judge) {
		String answer = null;
		try {
			answer = String.join("", writer.write(question.question(), sources).collectList().block());
			List<String> problems = AnswerChecks.problems(question, found, answer);
			Verdict verdict = answer.isBlank() ? null : judge.judge(question.question(), sources, answer);
			return new Result(question, sources, answer, problems, verdict, null);
		}
		catch (Exception e) { // a failed call says nothing about the quality of an answer: counted apart
			return new Result(question, sources, answer, List.of(), null, e.toString());
		}
	}

	private String report(List<Result> all, String model, String judgeModel) {
		List<Result> scored = all.stream().filter(r -> r.error() == null).toList();
		StringBuilder text = new StringBuilder("# Answer score\n\nWritten by %s, judged by %s.%n%n".formatted(model, judgeModel));
		if (!scored.isEmpty()) {
			text.append("**%d of %d answers pass every check.**%n%n| Check | Pass |%n|---|---|%n"
				.formatted(count(scored, Result::passes), scored.size()));
			line(text, "Supported by the sources (judge)", scored, r -> r.verdict() != null && r.verdict().supported().ok());
			line(text, "Answers the question (judge)", scored, r -> r.verdict() != null && r.verdict().answers().ok());
			line(text, "Right language (judge)", scored, r -> r.verdict() != null && r.verdict().language().ok());
			line(text, "Citations, facts, length, plain text (code)", scored, r -> r.problems().isEmpty());
		}
		text.append("%nCalls that failed, not scored: %d.%n".formatted(all.size() - scored.size()));
		Map<String, Double> tokens = new TreeMap<>();
		meters.find("gen_ai.client.token.usage")
			.meters()
			.forEach(m -> m.measure()
				.forEach(v -> tokens.merge(m.getId().getTag("gen_ai.response.model") + ", " + m.getId().getTag("gen_ai.token.type"),
						v.getValue(), Double::sum)));
		tokens.forEach((name, value) -> text.append("- Tokens, %s: %.0f%n".formatted(name, value)));
		text.append("\n## Answers with a problem\n\n| Question | Problem |\n|---|---|\n");
		all.stream().filter(r -> !r.passes()).forEach(r -> {
			List<String> problems = new ArrayList<>(r.problems());
			if (r.verdict() != null) {
				problems.addAll(r.verdict().problems());
			}
			if (r.error() != null) {
				problems.add("call failed: " + r.error());
			}
			text.append("| %s | %s |%n".formatted(r.question().question(),
					String.join("; ", problems).replaceAll("\\s+", " ").replace("|", "/")));
		});
		return text.toString();
	}

	private static void line(StringBuilder text, String name, List<Result> results, Predicate<Result> passes) {
		text.append("| %s | %d of %d |%n".formatted(name, count(results, passes), results.size()));
	}

	private static long count(List<Result> results, Predicate<Result> passes) {
		return results.stream().filter(passes).count();
	}

	record Result(EvalCase question, List<Source> sources, String answer, List<String> problems, Verdict verdict,
			String error) {

		boolean passes() {
			return error == null && problems.isEmpty() && verdict != null && verdict.problems().isEmpty();
		}

	}

}
