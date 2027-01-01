package fr.portfolio.bloom.catalog;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import fr.portfolio.bloom.catalog.CatalogItem.Level;

/**
 * What no search engine can compare in a text: a level, a maximum price, "the cheapest". The level and the maximum price
 * may be null.
 *
 * @param subject the question without these words
 */
public record Criteria(Level level, Integer maxPriceUsd, boolean cheapestFirst, String subject) {

	private static final Pattern CHEAPEST = pattern("cheapest|least expensive|lowest price|(?:la |le |les )?moins ch[èe]re?s?");

	private static final Pattern FREE = pattern("free(?! time)|gratuite?s?|gratuitement");

	private static final Pattern MAXIMUM = Pattern.compile(
			"(?:under|below|less than|up to|at most|max(?:imum)?|moins de|jusqu'à)\\s+(?:\\$\\s?(\\d{1,5})|(\\d{1,5})\\s?(?:\\$|dollars?|usd))",
			Pattern.CASE_INSENSITIVE);

	private static final Pattern BEGINNER = pattern("(?:for )?(?:(?:an? )?(?:absolute|complete|total) )?beginners?|entry[- ]level|(?:grande?s? )?débutante?s?|débuter");

	private static final Pattern INTERMEDIATE = pattern("intermediate|intermédiaires?");

	private static final Pattern ADVANCED = pattern("advanced|expert|avancée?s?");

	public static Criteria in(String question) {
		Level level = BEGINNER.matcher(question).find() ? Level.BEGINNER
				: INTERMEDIATE.matcher(question).find() ? Level.INTERMEDIATE
						: ADVANCED.matcher(question).find() ? Level.ADVANCED : null;
		Integer maximum = null;
		Matcher price = MAXIMUM.matcher(question);
		if (FREE.matcher(question).find()) {
			maximum = 0;
		}
		else if (price.find()) {
			maximum = Integer.valueOf(price.group(1) != null ? price.group(1) : price.group(2));
		}
		String subject = question;
		for (Pattern pattern : new Pattern[] { CHEAPEST, FREE, MAXIMUM, BEGINNER, INTERMEDIATE, ADVANCED }) {
			subject = pattern.matcher(subject).replaceAll(" ");
		}
		return new Criteria(level, maximum, CHEAPEST.matcher(question).find(), subject.strip());
	}

	public boolean none() {
		return level == null && maxPriceUsd == null && !cheapestFirst;
	}

	Criteria withoutLevel() {
		return new Criteria(null, maxPriceUsd, cheapestFirst, subject);
	}

	/** An unknown price is never presented as being within the budget. */
	boolean accepts(CatalogItem item) {
		return (level == null || item.level() == level)
				&& (maxPriceUsd == null || (item.priceUsd() != null && item.priceUsd() <= maxPriceUsd));
	}

	private static Pattern pattern(String words) {
		return Pattern.compile("(?<![\\p{L}\\p{N}])(?:" + words + ")(?![\\p{L}\\p{N}])",
				Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
	}

}
