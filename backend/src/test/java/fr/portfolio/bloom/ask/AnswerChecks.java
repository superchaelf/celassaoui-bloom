package fr.portfolio.bloom.ask;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What can be checked in an answer without AI. Each problem is one broken rule of ClaudeWriter's instructions. */
final class AnswerChecks {

	/** The instructions say 150; a few words more is not a failure. */
	private static final int MAXIMUM_WORDS = 165;

	private static final Pattern CITATION = Pattern.compile("\\[(\\d+)]");

	private static final Pattern MARKDOWN = Pattern.compile("\\*\\*|^#{1,6} |^```|]\\(http", Pattern.MULTILINE);

	private AnswerChecks() {
	}

	/** @param found readable ids of the sources given to Claude, in order: [1] is the first */
	static List<String> problems(EvalCase question, List<String> found, String answer) {
		List<String> problems = new ArrayList<>();
		if (answer.isBlank()) {
			return List.of("empty answer");
		}
		if (answer.contains("The model declined to answer")) {
			problems.add("declined");
		}
		if (answer.contains("[Answer cut")) {
			problems.add("cut before the end");
		}
		Set<String> cited = new LinkedHashSet<>();
		Matcher citation = CITATION.matcher(answer);
		while (citation.find()) {
			int number = citation.group(1).length() > 4 ? 0 : Integer.parseInt(citation.group(1));
			if (number < 1 || number > found.size()) {
				problems.add("cites [" + citation.group(1) + "], which does not exist");
			}
			else {
				cited.add(found.get(number - 1));
			}
		}
		// Without the right source, the answer cannot cite it: that is the search's failure, already counted there.
		if (question.expected().stream().anyMatch(found::contains) && question.expected().stream().noneMatch(cited::contains)) {
			problems.add("does not cite an expected source");
		}
		if (found.containsAll(question.expected())) {
			for (String fact : question.facts()) {
				Pattern whole = Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(fact) + "(?!\\d|[.,]\\d{3})",
						Pattern.CASE_INSENSITIVE);
				if (!whole.matcher(answer).find()) {
					problems.add("does not say \"" + fact + "\"");
				}
			}
		}
		int words = answer.strip().split("\\s+").length;
		if (words > MAXIMUM_WORDS) {
			problems.add(words + " words");
		}
		if (MARKDOWN.matcher(answer).find()) {
			problems.add("uses Markdown");
		}
		return problems;
	}

}
