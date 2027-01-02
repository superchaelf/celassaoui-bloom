package fr.portfolio.bloom.catalog;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

import com.fasterxml.jackson.annotation.JsonProperty;
import fr.portfolio.bloom.search.Source.Kind;

/**
 * A course or a certification. "note" holds what to know before signing up, and may be null. "cost" is the text shown
 * to people; "priceUsd" is the same price as a number, to filter and sort: 0 if free, null if it is not known.
 * "noCoding" is true only when the provider says so: false also means "not stated".
 */
public record CatalogItem(String id, Kind kind, String title, String provider, String url, Level level,
		List<String> skills, String cost, Integer priceUsd, String duration, String validity, boolean noCoding, String pick, String why, String note,
		LocalDate checkedOn) {

	/** From the easiest to the hardest. */
	public enum Level {

		@JsonProperty("Beginner")
		BEGINNER,

		@JsonProperty("Intermediate")
		INTERMEDIATE,

		@JsonProperty("Advanced")
		ADVANCED;

		String label() {
			return name().charAt(0) + name().substring(1).toLowerCase(Locale.ROOT);
		}

	}

	String searchText() {
		return "%s by %s. Level: %s. Skills: %s. Cost: %s. Duration: %s. %s%s".formatted(
				kind == Kind.COURSE ? "Course" : "Certification exam", provider, level.label(), String.join(", ", skills), cost,
				duration, why, note == null ? "" : " " + note);
	}

}
