package fr.portfolio.bloom.search;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** Keeps the words that say what a question is about: names, products, skills. */
public final class Words {

	/** Too common here to tell two texts apart, in English and in French. "AI" is in almost every one. */
	private static final Set<String> COMMON = Arrays.stream("""
			a an and any are about at be been best by can could did do does for from get give good has have how i in into is it
			me my need of on or our out please recommend should show some start take tell than that the their them there these
			this to top want was we were what whats when where which who why will with would you your
			au aux avec ce ces cette comment dans de des du elle en est et il je la le les leur leurs ma mes meilleur meilleure
			meilleurs meilleures mon nous on ou où par pas plus pour quel quelle quelles quels que qui quoi sa se ses son sont
			sur un une veux vous faire suivre
			ai ia artificial intelligence artificielle
			new news latest newest recent recently today week month announce announced headlines happened example examples
			actualité actualités actu actus nouveauté nouveautés nouvelle nouvelles dernière dernières dernier derniers récent
			récente récentes récents aujourd hui semaine mois neuf exemple annoncé
			course courses learn learning training tutorial tutorials cours formation formations apprendre
			certification certifications certificate certificat certificats certified exam exams examen examens"""
		.split("\\s+")).collect(Collectors.toUnmodifiableSet());

	private Words() {
	}

	public static String important(String question) {
		return Arrays.stream(question.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}+#.-]+"))
			.map(word -> word.replaceAll("^[.-]+|[.-]+$", ""))
			.filter(word -> word.length() > 1 && !COMMON.contains(word))
			.distinct()
			.collect(Collectors.joining(" "));
	}

}
