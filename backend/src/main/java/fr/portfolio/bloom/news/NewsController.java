package fr.portfolio.bloom.news;

import fr.portfolio.bloom.news.NewsService.News;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/news")
class NewsController {

	private final NewsService news;

	NewsController(NewsService news) {
		this.news = news;
	}

	@GetMapping
	News list() {
		return news.news();
	}

	// Requiring JSON makes the browser ask for a CORS permission this server never grants to other sites.
	@PostMapping(path = "/refresh", consumes = MediaType.APPLICATION_JSON_VALUE)
	News refresh() {
		news.refreshAll();
		return news.news();
	}

}
