package fr.portfolio.bloom.ask;

import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** A score is only worth something if perfect results pass and bad ones fail. */
class EvalScoringTest {

	private static final EvalCase EXAM = new EvalCase("certification", "cheapest AWS exam", List.of("aws"), "aws",
			List.of("gcp"), List.of("100"));

	@Test
	void perfectResultsPassEveryQuestion() throws Exception {
		assertThat(EvalCase.all()).hasSize(50).allSatisfy(question -> {
			List<String> ideal = question.first() == null ? question.expected()
					: Stream.concat(Stream.of(question.first()), question.expected().stream())
						.distinct()
						.toList();
			assertThat(SearchScore.of(question, ideal).passes()).isTrue();
		});
	}

	@Test
	void findingNothingPassesOnlyTheQuestionsWithoutAnswer() throws Exception {
		assertThat(EvalCase.all()).allSatisfy(question -> assertThat(SearchScore.of(question, List.of()).passes())
			.isEqualTo(question.shouldFindNothing()));
	}

	@Test
	void seesAWrongOrderAndAForbiddenSource() {
		SearchScore score = SearchScore.of(EXAM, List.of("gcp", "aws"));
		assertThat(score.problems()).containsExactly("first should be aws", "should not include gcp");
		assertThat(score.reciprocalRank()).isEqualTo(0.5);
	}

	@Test
	void acceptsAGoodAnswer() {
		assertThat(problems("The AWS AI Practitioner exam, at $100 [1].")).isEmpty();
	}

	@Test
	void refusesBadAnswers() {
		assertThat(problems("")).containsExactly("empty answer");
		assertThat(problems("It costs $1000 [1].")).isNotEmpty();
		assertThat(problems("It costs $100 [3].")).contains("cites [3], which does not exist",
				"does not cite an expected source");
		assertThat(problems("**It** costs $100 [1].")).containsExactly("uses Markdown");
		assertThat(problems("$100 [1] " + IntStream.range(0, 200).mapToObj(i -> "word").collect(Collectors.joining(" "))))
			.containsExactly("202 words");
	}

	@Test
	void doesNotBlameTheAnswerForAMissingSource() {
		assertThat(AnswerChecks.problems(EXAM, List.of("other"), "I do not have this information.")).isEmpty();
	}

	private static List<String> problems(String answer) {
		return AnswerChecks.problems(EXAM, List.of("aws", "other"), answer);
	}

}
