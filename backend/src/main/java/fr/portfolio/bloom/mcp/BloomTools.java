package fr.portfolio.bloom.mcp;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;

import fr.portfolio.bloom.catalog.CatalogItem;
import fr.portfolio.bloom.catalog.CatalogItem.Level;
import fr.portfolio.bloom.catalog.CatalogService;
import fr.portfolio.bloom.catalog.Criteria;
import fr.portfolio.bloom.news.NewsService;
import fr.portfolio.bloom.plan.PlanService;
import fr.portfolio.bloom.search.HybridSearch;
import fr.portfolio.bloom.search.Source;
import fr.portfolio.bloom.search.Source.Kind;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

/**
 * The tools offered over MCP, to the Python agent or any other MCP client. None of them can accept a
 * suggestion: only the web page does that. The rule is in the code, not just in a prompt.
 */
@Component
class BloomTools {

	private final HybridSearch search;

	private final NewsService news;

	private final CatalogService catalog;

	private final PlanService plan;

	BloomTools(HybridSearch search, NewsService news, CatalogService catalog, PlanService plan) {
		this.search = search;
		this.news = news;
		this.catalog = catalog;
		this.plan = plan;
	}

	@McpTool(name = "search_courses",
			description = "Searches the checked list of AI courses by meaning and by words. Returns id, level, cost, duration and why it was chosen.",
			annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, openWorldHint = false))
	List<CatalogItem> searchCourses(
			@McpToolParam(description = "Skill or goal, for example: build AI agents in Java") String query,
			@McpToolParam(description = "Beginner, Intermediate or Advanced. Other levels are returned only if nothing matches. Leave out for all levels",
					required = false) String level,
			@McpToolParam(description = "Maximum price in US dollars, 0 for free only. Entries with an unknown price are then left out",
					required = false) Integer maxPriceUsd,
			@McpToolParam(description = "True to keep only what needs no programming. In the results, noCoding false means required or not stated", required = false) Boolean noCoding) {
		return catalog.search(checked(query), Kind.COURSE, criteria(level, maxPriceUsd, noCoding), 5);
	}

	@McpTool(name = "search_certifications",
			description = "Searches the checked list of AI certifications by meaning and by words. Returns id, level, exam cost, validity and restrictions.",
			annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, openWorldHint = false))
	List<CatalogItem> searchCertifications(
			@McpToolParam(description = "Role, cloud or goal, for example: Azure agent developer") String query,
			@McpToolParam(description = "Beginner, Intermediate or Advanced. Other levels are returned only if nothing matches. Leave out for all levels",
					required = false) String level,
			@McpToolParam(description = "Maximum price in US dollars, 0 for free only. Entries with an unknown price are then left out",
					required = false) Integer maxPriceUsd,
			@McpToolParam(description = "True to keep only what needs no programming. In the results, noCoding false means required or not stated", required = false) Boolean noCoding) {
		return catalog.search(checked(query), Kind.CERTIFICATION, criteria(level, maxPriceUsd, noCoding), 5);
	}

	@McpTool(name = "search_news",
			description = "Searches recent AI news by meaning and by words. Leave the query empty for the newest headlines about AI in IT.",
			annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, openWorldHint = false))
	List<Source> searchNews(
			@McpToolParam(description = "Subject, or empty for the newest headlines", required = false) String query) {
		return query == null || query.isBlank() ? news.headlines(6) : search.search(checked(query), Kind.NEWS, 6);
	}

	@McpTool(name = "suggest_plan_item",
			description = "Suggests a course or certification for the learning plan. It is NOT added: a person must accept it in the app.",
			annotations = @McpAnnotations(readOnlyHint = false, destructiveHint = false, idempotentHint = true,
					openWorldHint = false))
	String suggestPlanItem(
			@McpToolParam(description = "The id returned by search_courses or search_certifications") String catalogId,
			@McpToolParam(description = "Target date to finish, as YYYY-MM-DD") String dueDate,
			@McpToolParam(description = "Why it fits this person, in one sentence") String reason) {
		LocalDate date;
		try {
			date = LocalDate.parse(dueDate);
		}
		catch (DateTimeParseException e) {
			throw new IllegalArgumentException("The due date must look like YYYY-MM-DD.");
		}
		return plan.suggest(catalogId, date, reason) ? "Suggestion saved. It waits for the person's decision."
				: "Already suggested or already in the plan: nothing changed.";
	}

	/** Read by hand: an agent may write "Beginner" or "BEGINNER", and both are clear. */
	private static Criteria criteria(String level, Integer maxPriceUsd, Boolean noCoding) {
		try {
			return new Criteria(level == null || level.isBlank() ? null : Level.valueOf(level.strip().toUpperCase(Locale.ROOT)),
					maxPriceUsd, false, Boolean.TRUE.equals(noCoding), "");
		}
		catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("The level must be Beginner, Intermediate or Advanced.");
		}
	}

	private static String checked(String query) {
		if (query.isBlank() || query.length() > 1000) {
			throw new IllegalArgumentException("The query must have between 1 and 1000 characters.");
		}
		return query;
	}

}
