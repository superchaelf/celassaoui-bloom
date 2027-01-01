package fr.portfolio.bloom.news;

import java.util.regex.Pattern;

/**
 * Sorts articles with keywords: instant, free and easy to explain. The first match wins, so the most
 * specific topics come first. Anything unmatched gets the default topic of its source.
 */
public enum Topic {

	SECURITY("security|secure|vulnerabilit\\w*|cyber\\w*|malware|attack\\w*|breach\\w*|hack\\w*|threat\\w*|prompt injection|sécurité|cyberattaque\\w*"),
	AGENTS("agents?|agentic|mcp|model context protocol|multi-agent|agentique\\w*"),
	DEV_TOOLS("developers?|code|coding|codex|copilot|github|sdk|api|apis|programming|software engineer\\w*|open[- ]source|python|java|développeu\\w*"),
	CLOUD("aws|bedrock|sagemaker|azure|foundry|google cloud|vertex|kubernetes|data cent(?:er|re)s?|infrastructure|gpus?|inference|chips?"),
	MODELS("llms?|gpt\\S*|claude|gemini|llama|mistral|qwen|gemma|language models?|foundation models?|reasoning|benchmarks?|fine-tun\\w*|embeddings?|transformers?|modèles? de langage"),
	INDUSTRY("(?!)");

	private static final Pattern AI = Pattern.compile(
			"(?<![\\p{L}\\p{N}])(?:ai|ia|a\\.i\\.|artificial intelligence|machine learning|genai|generative|agentic|agents?|mcp|llms?|gpt\\S*|claude|gemini|copilot|codex|bedrock|sagemaker|language models?)(?![\\p{L}\\p{N}])",
			Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

	private final Pattern keywords;

	Topic(String keywords) {
		this.keywords = Pattern.compile("(?<![\\p{L}\\p{N}])(?:" + keywords + ")(?![\\p{L}\\p{N}])",
				Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
	}

	static boolean mentionsAi(String text) {
		return AI.matcher(text).find();
	}

	/** The title decides first: a summary often mentions many subjects in passing. */
	public static Topic of(String title, String summary, Topic otherwise) {
		for (String text : new String[] { title, summary }) {
			for (Topic topic : values()) {
				if (topic.keywords.matcher(text).find()) {
					return topic;
				}
			}
		}
		return otherwise;
	}

}
