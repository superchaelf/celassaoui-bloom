package fr.portfolio.bloom.catalog;

import fr.portfolio.bloom.catalog.CatalogItem.Level;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class CriteriaTest {

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			free course for beginners            | BEGINNER | 0   | false
			un cours gratuit pour débuter        | BEGINNER | 0   | false
			exam for a complete beginner         | BEGINNER |     | false
			la certification la moins chère      |          |     | true
			the cheapest AWS exam                |          |     | true
			advanced exam under $250             | ADVANCED | 250 | false
			certification à moins de 150 dollars |          | 150 | false
			a course to follow in my free time   |          |     | false
			a course under 3 hours               |          |     | false
			""")
	void readsTheLevelAndThePrice(String question, Level level, Integer maximum, boolean cheapest) {
		Criteria criteria = Criteria.in(question);

		assertThat(criteria.level()).isEqualTo(level);
		assertThat(criteria.maxPriceUsd()).isEqualTo(maximum);
		assertThat(criteria.cheapestFirst()).isEqualTo(cheapest);
	}

	@Test
	void keepsTheSubject() {
		assertThat(Criteria.in("exam for a complete beginner").subject()).isEqualTo("exam");
		assertThat(Criteria.in("cheapest AWS exam").subject()).isEqualTo("AWS exam");
	}

}
