package fr.portfolio.bloom.ask;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * One question of eval/questions.json.
 *
 * @param expected sources that must all be found; empty when nothing should be
 * @param first the source that must come first, or null if the order does not matter
 * @param forbidden sources that must not appear, for example above the budget
 * @param facts words the answer must contain
 */
record EvalCase(String group, String question, List<String> expected, String first, List<String> forbidden,
		List<String> facts) {

	static List<EvalCase> all() throws IOException {
		try (InputStream stream = EvalCase.class.getResourceAsStream("/eval/questions.json")) {
			return JsonMapper.shared().readValue(stream, new TypeReference<List<EvalCase>>() {
			});
		}
	}

	boolean shouldFindNothing() {
		return expected.isEmpty();
	}

}
