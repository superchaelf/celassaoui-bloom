package fr.portfolio.bloom.ask;

import java.util.ArrayList;
import java.util.List;

/**
 * Compares the sources found with the ones expected.
 *
 * @param recall share of the expected sources that were found
 * @param reciprocalRank 1 if the first expected source is at the top, 1/2 if second, 0 if missing
 * @param problems why the question fails; empty if it passes
 */
record SearchScore(EvalCase question, List<String> found, double recall, double reciprocalRank, List<String> problems) {

	static SearchScore of(EvalCase question, List<String> found) {
		List<String> problems = new ArrayList<>();
		if (question.shouldFindNothing()) {
			if (!found.isEmpty()) {
				problems.add("should find nothing");
			}
			return new SearchScore(question, found, 0, 0, problems);
		}
		List<String> missing = question.expected().stream().filter(id -> !found.contains(id)).toList();
		if (!missing.isEmpty()) {
			problems.add("missing " + String.join(", ", missing));
		}
		if (question.first() != null && !found.isEmpty() && !found.get(0).equals(question.first())) {
			problems.add("first should be " + question.first());
		}
		List<String> intruders = question.forbidden().stream().filter(found::contains).toList();
		if (!intruders.isEmpty()) {
			problems.add("should not include " + String.join(", ", intruders));
		}
		double rank = found.stream().filter(question.expected()::contains).findFirst().map(id -> 1.0 / (found.indexOf(id) + 1)).orElse(0.0);
		double recall = 1 - (double) missing.size() / question.expected().size();
		return new SearchScore(question, found, recall, rank, problems);
	}

	boolean passes() {
		return problems.isEmpty();
	}

}
